package rasta.jah;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Semantic release management for jah. Local and CI releases.
 * Same commands, prompts, tag rules, release plan, and CI protocol as the reference.
 */
public final class Release {

    private static final Pattern SEMVER = Pattern.compile("v(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)");
    private static final String MARKER = "refs/tags/release-current";
    static final String WORKFLOW = "ci.yml";

    public record ReleasePlan(
            String tag,
            String oid,
            String commit,
            String base,
            String lock,
            String existing,
            boolean owned,
            String increment,
            boolean publicationStarted) {

        static ReleasePlan empty() {
            return new ReleasePlan("", "", "", "", "", "", false, "", false);
        }

        ReleasePlan withTag(String value) {
            return new ReleasePlan(value, oid, commit, base, lock, existing, owned, increment, publicationStarted);
        }

        ReleasePlan withOid(String value) {
            return new ReleasePlan(tag, value, commit, base, lock, existing, owned, increment, publicationStarted);
        }

        ReleasePlan withCommit(String value) {
            return new ReleasePlan(tag, oid, value, base, lock, existing, owned, increment, publicationStarted);
        }

        ReleasePlan withBaseLock(String newBase, String newLock) {
            return new ReleasePlan(tag, oid, commit, newBase, newLock, existing, owned, increment, publicationStarted);
        }

        ReleasePlan withExisting(String value) {
            return new ReleasePlan(tag, oid, commit, base, lock, value, owned, increment, publicationStarted);
        }

        ReleasePlan withOwned(boolean value) {
            return new ReleasePlan(tag, oid, commit, base, lock, existing, value, increment, publicationStarted);
        }

        ReleasePlan withIncrement(String value) {
            return new ReleasePlan(tag, oid, commit, base, lock, existing, owned, value, publicationStarted);
        }

        ReleasePlan withPublicationStarted(boolean value) {
            return new ReleasePlan(tag, oid, commit, base, lock, existing, owned, increment, value);
        }
    }

    public static final class ReleaseError extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public ReleaseError(String message) {
            super(message);
        }
    }

    private record Result(int code, String stdout, String stderr) {
    }

    private record RunInfo(long databaseId, String url) {
    }

    private final Map<String, String> environment;
    private final InputStream input;
    private final java.io.BufferedReader promptReader;
    private final PrintStream out;
    private final PrintStream err;
    private final Path initialDirectory;
    private Path directory;
    private final String remote;
    private Path planPath;
    private boolean ciMode;
    private ReleasePlan releasePlan = ReleasePlan.empty();
    private boolean needsPublication;

    public Release(Path directory, Map<String, String> environment, InputStream input,
            PrintStream out, PrintStream err) throws IOException {
        this.environment = environment;
        this.input = input;
        this.promptReader = new java.io.BufferedReader(
                new java.io.InputStreamReader(input, StandardCharsets.UTF_8));
        this.out = out;
        this.err = err;
        this.ciMode = inCi(environment);
        this.initialDirectory = directory == null ? Path.of("").toAbsolutePath() : directory;
        this.directory = this.initialDirectory;
        this.remote = environment.containsKey("RELEASE_REMOTE")
                ? environment.get("RELEASE_REMOTE") : "origin";
        this.directory = Path.of(git("rev-parse", "--show-toplevel"));
        this.planPath = planPath(git("rev-parse", "--git-path", "release-plan"));
    }

    public void execute(String command, boolean push, String ciCommand) throws IOException {
        try {
            switch (command) {
                case "version" -> out.println(version());
                case "list" -> listVersions();
                case "major", "minor", "patch" -> localRelease(parseIncrement(command), push);
                case "ci" -> {
                    ciMode = true;
                    switch (ciCommand == null ? "" : ciCommand) {
                        case "prepare" -> ciPrepare();
                        case "major", "minor", "patch" -> prepare(ciCommand);
                        case "publish" -> publish("");
                        case "cleanup" -> {
                            loadPlan();
                            throw new ReleaseError("Cleaning up an unsuccessful release.");
                        }
                        default -> throw new ReleaseError("Invalid ci command: " + ciCommand);
                    }
                }
                default -> throw new ReleaseError("Invalid release command: " + command);
            }
        } catch (RuntimeException | IOException e) {
            cleanup();
            throw e;
        }
    }

    private static boolean inCi(Map<String, String> env) {
        for (String key : List.of("CI", "GITHUB_ACTIONS")) {
            String value = env.get(key);
            if (value != null && (value.equalsIgnoreCase("true") || value.equals("1") || value.equalsIgnoreCase("yes"))) {
                return true;
            }
        }
        return false;
    }

    private Path planPath(String gitPath) {
        Path raw = Path.of(gitPath);
        return raw.isAbsolute() ? raw : directory.resolve(gitPath);
    }

    private String run(String... args) throws IOException {
        return exec(List.of(args), Map.of(), true, false).stdout().strip();
    }

    private String run(List<String> args) throws IOException {
        return exec(args, Map.of(), true, false).stdout().strip();
    }

    private String git(String... args) throws IOException {
        List<String> command = new ArrayList<>(args.length + 1);
        command.add("git");
        command.addAll(List.of(args));
        return run(command);
    }

    private String gitCheckFalse(String... args) throws IOException {
        List<String> command = new ArrayList<>(args.length + 1);
        command.add("git");
        command.addAll(List.of(args));
        Result result = exec(command, Map.of(), false, false);
        return result.code() == 0 ? result.stdout().strip() : "";
    }

    private Result exec(List<String> command, Map<String, String> extraEnv, boolean check, boolean live)
            throws IOException {
        Map<String, String> effectiveEnv = new LinkedHashMap<>(environment);
        if (ciMode) {
            effectiveEnv.put("GIT_TERMINAL_PROMPT", "0");
            effectiveEnv.put("GH_PROMPT_DISABLED", "1");
        }
        effectiveEnv.putAll(extraEnv);
        List<String> resolved = new ArrayList<>(command);
        resolved.set(0, resolveExecutable(command.get(0), effectiveEnv));
        if (java.io.File.pathSeparatorChar == ';'
                && (resolved.get(0).toLowerCase(java.util.Locale.ROOT).endsWith(".cmd")
                || resolved.get(0).toLowerCase(java.util.Locale.ROOT).endsWith(".bat"))) {
            for (int i = 1; i < resolved.size(); i++) {
                String argument = resolved.get(i);
                // cmd.exe treats the generated --created value as output redirection.
                if (argument.matches(">=\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z")) {
                    resolved.set(i, "\"" + argument + "\"");
                }
            }
        }
        ProcessBuilder builder = new ProcessBuilder(resolved).directory(directory.toFile());
        Map<String, String> processEnv = builder.environment();
        processEnv.clear();
        processEnv.putAll(effectiveEnv);
        Process process = builder.start();
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        Thread outPump = Thread.ofVirtual().start(() -> pump(process.getInputStream(), stdout, live ? out : null));
        Thread errPump = Thread.ofVirtual().start(() -> pump(process.getErrorStream(), stderr, live ? err : null));
        int code;
        try {
            code = process.waitFor();
            outPump.join();
            errPump.join();
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new ReleaseError("Interrupted.");
        }
        String stdoutText = stdout.toString(StandardCharsets.UTF_8);
        String stderrText = stderr.toString(StandardCharsets.UTF_8);
        if (check && code != 0) {
            String error = stderrText.strip();
            throw new ReleaseError(String.join(" ", command) + " failed (" + code + ")"
                    + (error.isEmpty() ? "" : ":\n" + error));
        }
        return new Result(code, stdoutText, stderrText);
    }


    private static String resolveExecutable(String command, Map<String, String> env) {
        if (command.contains("/") || command.contains("\\")) {
            return command;
        }
        String path = env.get("PATH");
        if (path == null || path.isEmpty()) {
            return command;
        }
        boolean windows = java.io.File.pathSeparatorChar == ';';
        List<String> extensions = windows ? List.of("", ".exe", ".cmd", ".bat") : List.of("");
        for (String directory : path.split(java.util.regex.Pattern.quote(java.io.File.pathSeparator))) {
            if (directory.isEmpty()) {
                directory = ".";
            }
            for (String extension : extensions) {
                Path candidate = Path.of(directory).resolve(command + extension);
                if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                    return candidate.toAbsolutePath().toString();
                }
            }
        }
        return command;
    }

    private static void pump(InputStream stream, ByteArrayOutputStream buffer, PrintStream live) {
        byte[] chunk = new byte[4096];
        try (stream) {
            int count;
            while ((count = stream.read(chunk)) != -1) {
                if (live != null) {
                    live.write(chunk, 0, count);
                    live.flush();
                } else {
                    buffer.write(chunk, 0, count);
                }
            }
        } catch (IOException ignored) {
            // Process closed its stream.
        }
    }

    private Map<String, String> remoteRefs() throws IOException {
        Map<String, String> refs = new LinkedHashMap<>();
        for (String line : git("ls-remote", "--tags", remote).split("\\R")) {
            if (line.isBlank()) {
                continue;
            }
            String[] parts = line.trim().split("\\s+");
            if (parts.length >= 2) {
                refs.put(parts[1], parts[0]);
            }
        }
        return refs;
    }

    private Map<String, String> syncTags() throws IOException {
        git("fetch", "--quiet", "--no-tags", remote, "refs/tags/v*:refs/tags/v*");
        Map<String, String> refs = remoteRefs();
        if (refs.containsKey(MARKER)) {
            git("fetch", "--quiet", "--no-tags", remote, "+" + MARKER + ":" + MARKER);
        } else {
            git("update-ref", "-d", MARKER);
        }
        return refs;
    }

    private record BaseLock(String base, String lock) {
    }

    private BaseLock readBase(Map<String, String> refs, String excluded) throws IOException {
        String lock = refs.getOrDefault(MARKER, "");
        List<String> tags = new ArrayList<>();
        for (String ref : refs.keySet()) {
            String tag = ref.startsWith("refs/tags/") ? ref.substring("refs/tags/".length()) : ref;
            if (!tag.equals(excluded) && versionTuple(tag).isPresent()) {
                tags.add(tag);
            }
        }
        if (!lock.isEmpty()) {
            git("fetch", "--quiet", "--no-tags", remote, lock);
            String metadata = git("cat-file", "tag", lock);
            String versionTag = "";
            for (String line : metadata.split("\\R")) {
                if (line.startsWith("Version: ")) {
                    versionTag = line.substring("Version: ".length());
                    break;
                }
            }
            if (versionTag.isEmpty() || versionTuple(versionTag).isEmpty()) {
                throw new ReleaseError("Invalid release-current metadata.");
            }
            tags.add(versionTag);
        }
        String base = tags.stream().max(Release::compareVersions).orElse("v0.0.0");
        return new BaseLock(base, lock);
    }

    private static String nextVersion(String base, String increment) {
        int[] v = versionTuple(base).orElseThrow(() -> new ReleaseError("Invalid version tag: " + base));
        return switch (increment) {
            case "major" -> "v" + (v[0] + 1) + ".0.0";
            case "minor" -> "v" + v[0] + "." + (v[1] + 1) + ".0";
            case "patch" -> "v" + v[0] + "." + v[1] + "." + (v[2] + 1);
            default -> throw new ReleaseError("Invalid release increment: " + increment);
        };
    }

    private static Optional<int[]> versionTuple(String tag) {
        Matcher matcher = SEMVER.matcher(tag);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        return Optional.of(new int[] {
                Integer.parseInt(matcher.group(1)),
                Integer.parseInt(matcher.group(2)),
                Integer.parseInt(matcher.group(3))
        });
    }

    private static int compareVersions(String left, String right) {
        int[] a = versionTuple(left).orElseThrow(() -> new ReleaseError("Invalid version tag: " + left));
        int[] b = versionTuple(right).orElseThrow(() -> new ReleaseError("Invalid version tag: " + right));
        for (int i = 0; i < 3; i++) {
            int cmp = Integer.compare(a[i], b[i]);
            if (cmp != 0) {
                return cmp;
            }
        }
        return 0;
    }

    private String version() throws IOException {
        List<String> exact = new ArrayList<>();
        for (String tag : git("tag", "--points-at", "HEAD").split("\\R")) {
            if (versionTuple(tag.strip()).isPresent()) {
                exact.add(tag.strip());
            }
        }
        if (!exact.isEmpty()) {
            return exact.stream().max(Release::compareVersions).orElseThrow();
        }
        List<String> tags = new ArrayList<>();
        for (String tag : git("tag", "--list").split("\\R")) {
            if (versionTuple(tag.strip()).isPresent()) {
                tags.add(tag.strip());
            }
        }
        String latest = tags.stream().max(Release::compareVersions).orElse("v0.0.0");
        String shortHead = git("rev-parse", "--short=7", "HEAD");
        int lastDot = latest.lastIndexOf('.');
        return latest.substring(0, lastDot) + "+" + shortHead;
    }

    private void listVersions() throws IOException {
        List<String> tags = new ArrayList<>();
        for (String tag : git("tag", "--list").split("\\R")) {
            if (versionTuple(tag.strip()).isPresent()) {
                tags.add(tag.strip());
            }
        }
        if (tags.isEmpty()) {
            out.println("No release tags found.");
            return;
        }
        tags.sort((a, b) -> compareVersions(b, a));
        for (String tag : tags) {
            out.println(tag);
        }
    }

    private void makeTag(String name, String message, Map<String, String> extraEnv) throws IOException {
        Map<String, String> env = new LinkedHashMap<>(extraEnv);
        env.put("GIT_COMMITTER_NAME", "Rasta releases");
        env.put("GIT_COMMITTER_EMAIL", "releases@rasta.invalid");
        env.put("GIT_COMMITTER_DATE", git("show", "-s", "--format=%cI", "HEAD"));
        List<String> command = List.of("git", "tag", "-a", name, "-m", message, "HEAD");
        exec(command, env, true, false);
    }

    private void makeTag(String name, String message) throws IOException {
        makeTag(name, message, Map.of());
    }

    private void output(boolean release, String version) throws IOException {
        String output = "release=" + (release ? "true" : "false") + "\nversion=" + version + "\n";
        out.print(output);
        out.flush();
        String githubOutput = environment.get("GITHUB_OUTPUT");
        if (githubOutput != null && !githubOutput.isBlank()) {
            Files.writeString(Path.of(githubOutput), output, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        }
    }

    private ReleasePlan readPlan() throws IOException {
        Path plan = planPath;
        if (!Files.exists(plan)) {
            return ReleasePlan.empty();
        }
        Map<String, String> values = new LinkedHashMap<>();
        boolean inSection = false;
        for (String line : Files.readAllLines(plan, StandardCharsets.UTF_8)) {
            String stripped = line.strip();
            if (stripped.isEmpty() || stripped.startsWith("#") || stripped.startsWith(";")) {
                continue;
            }
            if (stripped.startsWith("[") && stripped.endsWith("]")) {
                inSection = stripped.substring(1, stripped.length() - 1).equalsIgnoreCase("release");
                continue;
            }
            if (!inSection) {
                continue;
            }
            int separator = stripped.indexOf('=');
            if (separator < 0) {
                separator = stripped.indexOf(':');
            }
            if (separator > 0) {
                values.put(stripped.substring(0, separator).strip().toLowerCase(),
                        stripped.substring(separator + 1).strip());
            }
        }
        String increment = values.getOrDefault("increment", "");
        if (!increment.isEmpty() && !increment.equals("tag")
                && !increment.equals("major") && !increment.equals("minor") && !increment.equals("patch")) {
            throw new ReleaseError("Invalid release increment: " + increment);
        }
        return new ReleasePlan(
                values.getOrDefault("tag", ""),
                values.getOrDefault("oid", ""),
                values.getOrDefault("commit", ""),
                values.getOrDefault("base", ""),
                values.getOrDefault("lock", ""),
                values.getOrDefault("existing", ""),
                parseBool(values.get("owned"), false),
                increment,
                parseBool(values.get("publicationstarted"), false));
    }

    private static boolean parseBool(String value, boolean fallback) {
        if (value == null) {
            return fallback;
        }
        return switch (value.strip().toLowerCase()) {
            case "1", "yes", "true", "on" -> true;
            case "0", "no", "false", "off" -> false;
            default -> fallback;
        };
    }

    private void writePlan(ReleasePlan plan) throws IOException {
        String content = "[release]\n"
                + "tag = " + plan.tag() + "\n"
                + "oid = " + plan.oid() + "\n"
                + "commit = " + plan.commit() + "\n"
                + "base = " + plan.base() + "\n"
                + "lock = " + plan.lock() + "\n"
                + "existing = " + plan.existing() + "\n"
                + "owned = " + (plan.owned() ? "true" : "false") + "\n"
                + "increment = " + (plan.increment() == null ? "" : plan.increment()) + "\n"
                + "publicationstarted = " + (plan.publicationStarted() ? "true" : "false") + "\n";
        String name = planPath.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String tempName = dot > 0 ? name.substring(0, dot) + ".tmp" : name + ".tmp";
        Path temporary = planPath.resolveSibling(tempName);
        Files.writeString(temporary, content, StandardCharsets.UTF_8);
        Files.move(temporary, planPath, StandardCopyOption.REPLACE_EXISTING);
    }

    private void loadPlan() throws IOException {
        ReleasePlan plan = readPlan();
        if (plan.tag().isEmpty()) {
            throw new ReleaseError("No prepared release. Run ci prepare or ci patch first.");
        }
        releasePlan = plan;
    }

    private void restoreAttempt(String increment) throws IOException {
        ReleasePlan plan = readPlan();
        if (plan.owned() && plan.tag() != null && !plan.tag().isEmpty()
                && (increment == null || plan.increment().equals(increment))
                && (increment == null || plan.commit().equals(git("rev-parse", "HEAD")))) {
            if (gitCheckFalse("rev-parse", "--verify", "refs/tags/" + plan.tag()).equals(plan.oid())) {
                releasePlan = plan;
            }
        }
    }

    private List<String> tagsAtHead() throws IOException {
        List<String> tags = new ArrayList<>();
        for (String tag : git("tag", "--points-at", "HEAD").split("\\R")) {
            if (versionTuple(tag.strip()).isPresent()) {
                tags.add(tag.strip());
            }
        }
        tags.sort((a, b) -> compareVersions(b, a));
        return tags;
    }

    private void savePlan(String sha, String base, String lock, String increment) throws IOException {
        releasePlan = releasePlan.withBaseLock(base, lock)
                .withCommit(sha)
                .withExisting("")
                .withIncrement(increment)
                .withPublicationStarted(false);
        writePlan(releasePlan);
        needsPublication = true;
        if (!ciMode) {
            out.println("Provisional version " + releasePlan.tag()
                    + "; not committed until its tag is pushed.");
            out.flush();
        }
        output(true, releasePlan.tag());
    }

    private void prepare(String increment, String inputTag) throws IOException {
        warnCiChanges();
        restoreAttempt(increment);
        Map<String, String> refs = syncTags();
        String sha = git("rev-parse", "HEAD");
        List<String> exact = tagsAtHead();
        ReleasePlan previous = readPlan();
        if (inputTag != null && !inputTag.isEmpty()) {
            if (versionTuple(inputTag).isEmpty() || !exact.contains(inputTag)) {
                throw new ReleaseError("The pushed tag must be a valid version tag identifying this commit.");
            }
        }
        if (!exact.isEmpty()) {
            String tag = inputTag != null && !inputTag.isEmpty() ? inputTag : exact.get(0);
            releasePlan = releasePlan.withTag(tag)
                    .withOid(git("rev-parse", "refs/tags/" + tag));
            if (exact.size() > 1) {
                err.println("WARNING: multiple version tags already identify HEAD; using " + tag + ".");
            }
            BaseLock baseLock = readBase(refs, tag);
            releasePlan = releasePlan.withBaseLock(baseLock.base(), baseLock.lock());
            if (refs.get("refs/tags/" + tag) != null) {
                releasePlan = releasePlan.withOwned(false);
                needsPublication = false;
                if (previous.tag().equals(tag)) {
                    writePlan(previous.withOwned(false));
                }
                output(false, tag);
                return;
            }
            boolean owned = previous.tag().equals(tag)
                    && previous.oid().equals(releasePlan.oid())
                    && previous.owned();
            releasePlan = releasePlan.withOwned(owned);
            if (owned) {
                if (!baseLock.base().equals(previous.base()) || !baseLock.lock().equals(previous.lock())) {
                    throw new ReleaseError("Version conflict: remote tags advanced since this local tag was prepared.");
                }
            }
            savePlan(sha, baseLock.base(), baseLock.lock(), increment);
            return;
        }
        BaseLock baseLock = readBase(refs, "");
        if ("tag".equals(increment)) {
            throw new ReleaseError("The requested version tag does not identify this commit.");
        }
        String tag = nextVersion(baseLock.base(), increment);
        if (refs.get("refs/tags/" + tag) != null) {
            throw new ReleaseError("Version conflict: " + tag + " already exists on GitHub.");
        }
        releasePlan = releasePlan.withTag(tag);
        makeTag(tag, message(tag, sha));
        releasePlan = releasePlan.withOid(git("rev-parse", "refs/tags/" + tag))
                .withOwned(true);
        savePlan(sha, baseLock.base(), baseLock.lock(), increment);
    }

    private void prepare(String increment) throws IOException {
        prepare(increment, "");
    }

    private static String message(String version, String sha) {
        return "Release " + version + "\n\nVersion: " + version + "\nCommit: " + sha;
    }

    private void publish(String branch) throws IOException {
        warnCiChanges();
        loadPlan();
        if (branch == null || branch.isEmpty()) {
            if (!"true".equals(environment.get("GITHUB_ACTIONS"))
                    || !"true".equals(environment.get("PIPELINE_SUCCESS"))) {
                throw new ReleaseError("ci publish requires the final successful pipeline step.");
            }
        }
        if (!git("rev-parse", "HEAD").equals(releasePlan.commit())) {
            throw new ReleaseError("The checked out commit changed.");
        }
        Map<String, String> refs = remoteRefs();
        String publishedOid = refs.get("refs/tags/" + releasePlan.tag());
        if (publishedOid != null) {
            if (!publishedOid.equals(releasePlan.oid())) {
                throw new ReleaseError("Version conflict: the published version tag differs. Version tags are immutable.");
            }
            releasePlan = releasePlan.withOwned(false);
            writePlan(releasePlan);
            syncTags();
            out.println("Using already published immutable tag " + releasePlan.tag() + ".");
            if (branch != null && !branch.isEmpty()) {
                exec(List.of("git", "push", "--no-follow-tags", "--atomic", remote,
                        "HEAD:refs/heads/" + branch), Map.of(), true, true);
            }
            return;
        }
        BaseLock baseLock = readBase(refs, releasePlan.tag());
        if (!baseLock.base().equals(releasePlan.base())
                || !baseLock.lock().equals(releasePlan.lock())
                || !refs.getOrDefault("refs/tags/" + releasePlan.tag(), "").equals(releasePlan.existing())) {
            throw new ReleaseError("Version conflict: remote tags changed during the build.");
        }
        for (Map.Entry<String, String> entry : refs.entrySet()) {
            String ref = entry.getKey();
            String oid = entry.getValue();
            String tag = ref.startsWith("refs/tags/") ? ref.substring("refs/tags/".length()) : ref;
            if (versionTuple(tag).isPresent()) {
                String peeled = refs.getOrDefault(ref + "^{}", oid);
                if (peeled.equals(releasePlan.commit())) {
                    throw new ReleaseError("Version conflict: this commit already has published version " + tag + ".");
                }
            }
        }
        if (!git("rev-parse", "refs/tags/" + releasePlan.tag()).equals(releasePlan.oid())) {
            throw new ReleaseError("The prepared local tag changed.");
        }
        git("update-ref", "-d", MARKER);
        makeTag("release-current", message(releasePlan.tag(), releasePlan.commit()));
        releasePlan = releasePlan.withPublicationStarted(true);
        writePlan(releasePlan);
        List<String> push = new ArrayList<>(List.of("git", "push", "--no-follow-tags", "--atomic", remote,
                "--force-with-lease=" + MARKER + ":" + releasePlan.lock(),
                "--force-with-lease=refs/tags/" + releasePlan.tag() + ":",
                "refs/tags/" + releasePlan.tag() + ":refs/tags/" + releasePlan.tag(),
                MARKER + ":" + MARKER));
        if (branch != null && !branch.isEmpty()) {
            push.add("HEAD:refs/heads/" + branch);
        }
        exec(push, Map.of(), true, true);
        releasePlan = releasePlan.withOwned(false);
        writePlan(releasePlan);
        syncTags();
        out.println("Published " + releasePlan.tag() + " to " + remote + ".");
        out.flush();
    }

    private void waitRun(String event, String commit, String branch, String createdAfter) throws IOException {
        for (int attempt = 0; attempt < 60; attempt++) {
            List<String> arguments = new ArrayList<>(List.of("gh", "run", "list", "--workflow", WORKFLOW,
                    "--event", event, "--commit", commit, "--limit", "100", "--json", "databaseId,url"));
            if (branch != null && !branch.isEmpty()) {
                arguments.add("--branch");
                arguments.add(branch);
            }
            if (createdAfter != null && !createdAfter.isEmpty()) {
                arguments.add("--created");
                arguments.add(">=" + createdAfter);
            }
            List<RunInfo> runs = workflowRuns(JsonParser.parseString(run(arguments)));
            if (!runs.isEmpty()) {
                RunInfo match = runs.get(0);
                out.println("GitHub Actions: " + match.url());
                out.flush();
                exec(List.of("gh", "run", "watch", Long.toString(match.databaseId()), "--exit-status"),
                        Map.of(), true, true);
                return;
            }
            try {
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ReleaseError("Interrupted.");
            }
        }
        throw new ReleaseError("Timed out waiting for the GitHub workflow to start.");
    }

    private static List<RunInfo> workflowRuns(JsonElement payload) {
        if (payload == null || !payload.isJsonArray()) {
            throw new ReleaseError("Expected a list from gh run list.");
        }
        JsonArray array = payload.getAsJsonArray();
        List<RunInfo> runs = new ArrayList<>();
        for (JsonElement element : array) {
            if (!element.isJsonObject()) {
                throw new ReleaseError("Invalid workflow run from gh run list.");
            }
            JsonObject item = element.getAsJsonObject();
            JsonElement id = item.get("databaseId");
            JsonElement url = item.get("url");
            if (id == null || !id.isJsonPrimitive() || !id.getAsJsonPrimitive().isNumber()
                    || id.getAsString().matches(".*[.eE].*")
                    || url == null || !url.isJsonPrimitive() || !url.getAsJsonPrimitive().isString()) {
                throw new ReleaseError("Workflow run needs an integer databaseId and a URL string.");
            }
            runs.add(new RunInfo(id.getAsLong(), url.getAsString()));
        }
        return runs;
    }

    private void warnCiChanges() throws IOException {
        if (ciMode) {
            String status = git("status", "--short");
            if (!status.isEmpty()) {
                err.println("WARNING: CI checkout has pending changes. CI never stages or commits files; "
                        + "release tags use the current commit.\n" + status);
            }
        }
    }

    private void localRelease(String increment, boolean push) throws IOException {
        if (ciMode) {
            prepare(increment);
            out.println("Prepared on the current commit in CI. Use ci publish after the pipeline succeeds.");
            return;
        }
        String branch = gitCheckFalse("symbolic-ref", "--quiet", "--short", "HEAD");
        if (branch.isEmpty()) {
            throw new ReleaseError("Check out a branch before releasing.");
        }
        restoreAttempt(null);
        cleanup();
        Map<String, String> refs = syncTags();
        BaseLock baseLock = readBase(refs, "");
        String proposedTag = nextVersion(baseLock.base(), increment);
        String status = git("status", "--short");
        if (status.isEmpty()) {
            List<String> exact = tagsAtHead();
            proposedTag = !exact.isEmpty() ? exact.get(0) : proposedTag;
        }
        if (!status.isEmpty()) {
            err.println("Repository has uncommitted changes:\n" + status);
            String message = "Release " + proposedTag;
            if (!confirm("Add and commit all changes with message '" + message + "'?")) {
                throw new ReleaseError("Aborted due to uncommitted changes.");
            }
            git("add", "-A");
            exec(List.of("git", "commit", "-m", message), Map.of(), true, true);
            if (!git("status", "--porcelain").isEmpty()) {
                throw new ReleaseError("Pending changes remain after committing; release aborted.");
            }
        }
        if (!push) {
            push = confirm("Push branch " + branch + " and release " + proposedTag + " through the GitHub pipeline?");
        }
        if (!push) {
            cleanup();
            out.println("Release cancelled. No new version was published.");
            return;
        }
        String sha = git("rev-parse", "HEAD");
        prepare(increment);
        run("gh", "auth", "status");
        String remoteBranch = git("ls-remote", "--heads", remote, "refs/heads/" + branch);
        boolean branchChanged = remoteBranch.isBlank() || !remoteBranch.strip().split("\\s+")[0].equals(sha);
        String started = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'")
                .withZone(ZoneOffset.UTC).format(Instant.now());
        if (needsPublication) {
            publish(branch);
        } else {
            exec(List.of("git", "push", "--no-follow-tags", "--atomic", remote,
                    "HEAD:refs/heads/" + branch), Map.of(), true, true);
        }
        String event = "push";
        if (!branchChanged) {
            run("gh", "workflow", "run", WORKFLOW, "--ref", branch,
                    "-f", "version=" + releasePlan.tag());
            event = "workflow_dispatch";
        }
        waitRun(event, sha, branch, started);
    }

    private void ciPrepare() throws IOException {
        if (!"true".equals(environment.get("GITHUB_ACTIONS"))) {
            throw new ReleaseError("ci prepare is for GitHub Actions.");
        }
        if ("tag".equals(environment.get("GITHUB_REF_TYPE"))) {
            prepare("tag", environment.getOrDefault("GITHUB_REF_NAME", ""));
        } else if ("master".equals(environment.get("GITHUB_REF_NAME"))
                || "main".equals(environment.get("GITHUB_REF_NAME"))) {
            prepare("patch");
        } else {
            syncTags();
            output(false, version());
        }
    }

    private void cleanup() {
        if (!releasePlan.owned() || releasePlan.tag() == null || releasePlan.tag().isEmpty()) {
            return;
        }
        try {
            String remoteOid = remoteRefs().get("refs/tags/" + releasePlan.tag());
            if (releasePlan.oid().equals(remoteOid)) {
                releasePlan = releasePlan.withOwned(false);
                try {
                    writePlan(releasePlan);
                } catch (IOException e) {
                    throw new ReleaseError(e.getMessage());
                }
                out.println("Version " + releasePlan.tag() + " is already committed on " + remote
                        + "; preserving its tag.");
                out.flush();
                return;
            }
        } catch (ReleaseError | IOException error) {
            if (releasePlan.publicationStarted()) {
                err.println("Cannot verify the remote outcome for " + releasePlan.tag() + ": " + error.getMessage()
                        + ". Rolling back only the local provisional tag; remote tags are untouched. "
                        + "Check GitHub Actions for the publication outcome.");
            }
        }
        try {
            git("update-ref", "-d", "refs/tags/" + releasePlan.tag(), releasePlan.oid());
        } catch (ReleaseError | IOException error) {
            err.println("Cannot roll back changed local tag " + releasePlan.tag() + ": " + error.getMessage());
            return;
        }
        releasePlan = releasePlan.withOwned(false);
        try {
            writePlan(releasePlan);
        } catch (IOException e) {
            err.println("Cannot write release plan during cleanup: " + e.getMessage());
        }
        try {
            syncTags();
        } catch (ReleaseError | IOException error) {
            err.println("Tag synchronization during cleanup failed: " + error.getMessage());
        }
        err.println("Rolled back unpublished version tag " + releasePlan.tag() + ".");
    }

    private boolean confirm(String question) {
        out.print(question + " (y/N) ");
        out.flush();
        try {
            String line = promptReader.readLine();
            if (line == null) {
                return false;
            }
            String value = line.strip().toLowerCase();
            return value.equals("y") || value.equals("yes");
        } catch (IOException e) {
            return false;
        }
    }

    private static String parseIncrement(String value) {
        if (!value.equals("major") && !value.equals("minor") && !value.equals("patch")) {
            throw new ReleaseError("Invalid release increment: " + value);
        }
        return value;
    }
}
