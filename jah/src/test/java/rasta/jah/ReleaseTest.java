package rasta.jah;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReleaseTest {

    @TempDir
    Path dir;

    private Path repo;
    private Path bare;
    private Map<String, String> env;

    private record Result(int code, String out, String err) {
    }

    private static String git(Path cwd, String... args) throws Exception {
        List<String> command = new ArrayList<>();
        command.add("git");
        command.addAll(List.of(args));
        ProcessBuilder builder = new ProcessBuilder(command).directory(cwd.toFile());
        builder.redirectErrorStream(true);
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        int code = process.waitFor();
        if (code != 0) {
            throw new AssertionError("git " + String.join(" ", args) + " failed (" + code + "): " + output);
        }
        return output;
    }

    @BeforeEach
    void setUpRepository() throws Exception {
        repo = dir.resolve("repo");
        Files.createDirectories(repo);
        git(repo, "init", "-q", "-b", "main");
        git(repo, "config", "user.name", "Tester");
        git(repo, "config", "user.email", "tester@example.invalid");
        Files.writeString(repo.resolve("README.md"), "one\n");
        git(repo, "add", "-A");
        git(repo, "commit", "-qm", "initial");

        bare = dir.resolve("remote.git");
        git(dir, "init", "--bare", "-q", bare.toString());
        git(repo, "remote", "add", "origin", bare.toString());
        git(repo, "push", "-q", "-u", "origin", "main");

        env = new HashMap<>(System.getenv());
        env.remove("CI");
        env.remove("GITHUB_ACTIONS");
        env.remove("GITHUB_OUTPUT");
        env.remove("GITHUB_REF_NAME");
        env.remove("GITHUB_REF_TYPE");
        env.remove("PIPELINE_SUCCESS");
        env.remove("RELEASE_REMOTE");
    }

    private Result release(String input, String... args) throws Exception {
        return release(env, input, args);
    }

    private Result release(Map<String, String> environment, String input, String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = ReleaseCli.run(args, repo, environment,
                new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        return new Result(code,
                out.toString(StandardCharsets.UTF_8).replace("\r\n", "\n"),
                err.toString(StandardCharsets.UTF_8).replace("\r\n", "\n"));
    }

    private void tag(String name) throws Exception {
        git(repo, "tag", name);
    }

    @Test
    void helpAndArgumentErrorsMatchOptions() throws Exception {
        Result help = release("", "--help");
        assertEquals(0, help.code());
        assertTrue(help.out().contains("major / minor"), help.out());
        assertTrue(help.out().contains("jah release ci --help"), help.out());

        Result incrementHelp = release("", "minor", "--help");
        assertEquals(0, incrementHelp.code());
        assertTrue(incrementHelp.out().contains("--push, -y, --yes"), incrementHelp.out());

        assertEquals(2, release("").code());
        Result unknown = release("", "dub");
        assertEquals(2, unknown.code());
        assertTrue(unknown.err().contains("invalid choice: 'dub'"), unknown.err());
        Result badFlag = release("", "patch", "--bogus");
        assertEquals(2, badFlag.code());
        assertTrue(badFlag.err().contains("unrecognized arguments: --bogus"), badFlag.err());
        assertEquals(2, release("", "version", "extra").code());
        Result ciHelp = release("", "ci", "--help");
        assertEquals(0, ciHelp.code());
        assertTrue(ciHelp.out().contains("{major,minor,patch,prepare,publish,cleanup}"), ciHelp.out());
        Result ciStageHelp = release("", "ci", "publish", "--help");
        assertEquals(0, ciStageHelp.code());
        assertTrue(ciStageHelp.out().contains("PIPELINE_SUCCESS=true"), ciStageHelp.out());
        assertEquals(2, release("", "ci").code());
    }

    @Test
    void versionAndListUseLocalTags() throws Exception {
        String shortHead = git(repo, "rev-parse", "--short=7", "HEAD");
        Result before = release("", "version");
        assertEquals(0, before.code(), before.err());
        assertEquals("v0.0+" + shortHead + "\n", before.out());
        Result listBefore = release("", "list");
        assertEquals(0, listBefore.code(), listBefore.err());
        assertEquals("No release tags found.\n", listBefore.out());

        git(repo, "tag", "v1.0.0");
        git(repo, "tag", "v1.2.3");
        git(repo, "tag", "release-current");
        Result exact = release("", "version");
        assertEquals("v1.2.3\n", exact.out());
        Result list = release("", "list");
        assertEquals("v1.2.3\nv1.0.0\n", list.out());

        Files.writeString(repo.resolve("README.md"), "two\n");
        git(repo, "add", "-A");
        git(repo, "commit", "-qm", "second");
        String nextShort = git(repo, "rev-parse", "--short=7", "HEAD");
        Result next = release("", "version");
        assertEquals("v1.2+" + nextShort + "\n", next.out());
    }

    @Test
    void ciPrepareCreatesPlanAndCleanupRollsBackOwnedTag() throws Exception {
        Map<String, String> ci = new HashMap<>(env);
        ci.put("GITHUB_ACTIONS", "true");
        Path githubOutput = dir.resolve("github-output.txt");
        ci.put("GITHUB_OUTPUT", githubOutput.toString());

        Result prepared = release(ci, "", "ci", "patch");
        assertEquals(0, prepared.code(), prepared.err());
        assertTrue(prepared.out().contains("release=true\nversion=v0.0.1\n"), prepared.out());

        assertEquals("v0.0.1", git(repo, "describe", "--tags", "--exact-match", "HEAD"));
        String plan = Files.readString(repo.resolve(".git/release-plan"));
        assertTrue(plan.contains("tag = v0.0.1"), plan);
        assertTrue(plan.contains("owned = true"), plan);
        String tagObject = git(repo, "cat-file", "tag", "v0.0.1");
        assertTrue(tagObject.contains("tagger Rasta releases <releases@rasta.invalid>"), tagObject);
        assertTrue(tagObject.contains("Version: v0.0.1"), tagObject);
        assertTrue(Files.readString(githubOutput).contains("release=true\nversion=v0.0.1\n"));

        Result cleanup = release(ci, "", "ci", "cleanup");
        assertEquals(1, cleanup.code());
        assertTrue(cleanup.err().contains("Cleaning up an unsuccessful release."), cleanup.err());
        assertTrue(cleanup.err().contains("Rolled back unpublished version tag v0.0.1."), cleanup.err());
        assertEquals("", git(repo, "tag", "--list", "v0.0.1"));
        assertTrue(Files.readString(repo.resolve(".git/release-plan")).contains("owned = false"));
    }

    @Test
    void ciPrepareHandlesEventsAndExistingTags() throws Exception {
        Map<String, String> branch = new HashMap<>(env);
        branch.put("GITHUB_ACTIONS", "true");
        branch.put("GITHUB_REF_TYPE", "branch");
        branch.put("GITHUB_REF_NAME", "feature");
        Result feature = release(branch, "", "ci", "prepare");
        assertEquals(0, feature.code(), feature.err());
        assertTrue(feature.out().startsWith("release=false\nversion=v0.0+"), feature.out());

        branch.put("GITHUB_REF_NAME", "main");
        Result main = release(branch, "", "ci", "prepare");
        assertEquals(0, main.code(), main.err());
        assertTrue(main.out().contains("release=true\nversion=v0.0.1\n"), main.out());
        assertEquals("v0.0.1", git(repo, "describe", "--tags", "--exact-match", "HEAD"));

        Map<String, String> tag = new HashMap<>(env);
        tag.put("GITHUB_ACTIONS", "true");
        tag.put("GITHUB_REF_TYPE", "tag");
        tag.put("GITHUB_REF_NAME", "v1.0.0");
        tag("v1.0.0");
        Result tagged = release(tag, "", "ci", "prepare");
        assertEquals(0, tagged.code(), tagged.err());
        assertTrue(tagged.out().contains("release=true\nversion=v1.0.0\n"), tagged.out());

        Map<String, String> notGithub = new HashMap<>(env);
        Result refused = release(notGithub, "", "ci", "prepare");
        assertEquals(1, refused.code());
        assertTrue(refused.err().contains("ci prepare is for GitHub Actions."), refused.err());
    }

    @Test
    void ciPublishPushesTagsAtomicallyAndIsIdempotent() throws Exception {
        Map<String, String> ci = new HashMap<>(env);
        ci.put("GITHUB_ACTIONS", "true");
        Result prepared = release(ci, "", "ci", "patch");
        assertEquals(0, prepared.code(), prepared.err());

        Map<String, String> publishEnv = new HashMap<>(ci);
        publishEnv.put("PIPELINE_SUCCESS", "true");
        Result published = release(publishEnv, "", "ci", "publish");
        assertEquals(0, published.code(), published.err());
        assertTrue(published.out().contains("Published v0.0.1 to origin."), published.out());

        String remoteTags = git(dir, "--git-dir", bare.toString(), "tag", "--list");
        assertTrue(remoteTags.contains("v0.0.1"), remoteTags);
        assertTrue(remoteTags.contains("release-current"), remoteTags);
        assertTrue(git(repo, "ls-remote", "--tags", "origin").contains("refs/tags/v0.0.1"));
        assertTrue(Files.readString(repo.resolve(".git/release-plan")).contains("owned = false"));

        Result again = release(publishEnv, "", "ci", "publish");
        assertEquals(0, again.code(), again.err());
        assertTrue(again.out().contains("Using already published immutable tag v0.0.1."), again.out());

        Map<String, String> noPipeline = new HashMap<>(ci);
        Result refused = release(noPipeline, "", "ci", "publish");
        assertEquals(1, refused.code());
        assertTrue(refused.err().contains("ci publish requires the final successful pipeline step."), refused.err());
    }

    @Test
    void localReleasePromptsCommitAndPushPrompt() throws Exception {
        Result cancel = release("n\n", "patch");
        assertEquals(0, cancel.code(), cancel.err());
        assertTrue(cancel.out().contains("Push branch main and release v0.0.1 through the GitHub pipeline? (y/N) "), cancel.out());
        assertTrue(cancel.out().contains("Release cancelled. No new version was published."), cancel.out());
        assertEquals("", git(repo, "tag", "--list", "v*"));

        Files.writeString(repo.resolve("README.md"), "dirty\n");
        Result dirtyCancel = release("n\n", "patch");
        assertEquals(1, dirtyCancel.code());
        assertTrue(dirtyCancel.err().contains("Repository has uncommitted changes:"), dirtyCancel.err());
        assertTrue(dirtyCancel.err().contains("Aborted due to uncommitted changes."), dirtyCancel.err());
        assertFalse(git(repo, "log", "-1", "--format=%s").equals("Release v0.0.1"));

        Result dirtyCommitCancel = release("y\nn\n", "patch");
        assertEquals(0, dirtyCommitCancel.code(), dirtyCommitCancel.err());
        assertEquals("Release v0.0.1", git(repo, "log", "-1", "--format=%s"));
        assertTrue(dirtyCommitCancel.out().contains("Release cancelled. No new version was published."), dirtyCommitCancel.out());
        assertEquals("", git(repo, "tag", "--list", "v*"));

        git(repo, "checkout", "-q", "--detach");
        Result detached = release("", "patch");
        assertEquals(1, detached.code());
        assertTrue(detached.err().contains("Check out a branch before releasing."), detached.err());
    }

    @Test
    void pushRunsPipelineAndFollowsWorkflowRun() throws Exception {
        Path bin = dir.resolve("bin");
        Files.createDirectories(bin);
        boolean windows = java.io.File.pathSeparatorChar == ';';
        Path gh = bin.resolve(windows ? "gh.cmd" : "gh");
        Files.writeString(gh, windows ? """
                @echo off
                if "%1 %2"=="run list" echo [{"databaseId":49870915780,"url":"https://example.test/runs/49870915780"}]
                if "%1 %2"=="run watch" if not "%3"=="49870915780" exit /b 1
                if "%1 %2"=="workflow run" echo %* | findstr /C:"version=v0.0.1" >nul
                exit /b %ERRORLEVEL%
                """ : """
                #!/bin/sh
                case "$1 $2" in
                  "auth status") exit 0 ;;
                  "run list") printf '[{"databaseId":49870915780,"url":"https://example.test/runs/49870915780"}]\\n'; exit 0 ;;
                  "run watch")
                    if [ "$3" != "49870915780" ]; then exit 1; fi
                    exit 0 ;;
                  "workflow run")
                    case " $* " in *" version=v0.0.1 "*) exit 0 ;; *) exit 1 ;; esac
                    ;;
                esac
                exit 0
                """);
        gh.toFile().setExecutable(true);
        env.put("PATH", bin + java.io.File.pathSeparator + env.getOrDefault("PATH", ""));

        Result released = release("y\n", "patch", "--push");
        assertEquals(0, released.code(), released.err());
        assertTrue(released.out().contains("Provisional version v0.0.1; not committed until its tag is pushed."), released.out());
        assertTrue(released.out().contains("Published v0.0.1 to origin."), released.out());
        assertTrue(released.out().contains("GitHub Actions: https://example.test/runs/49870915780"), released.out());
        assertTrue(git(repo, "ls-remote", "--heads", "origin", "refs/heads/main").contains(git(repo, "rev-parse", "HEAD")));
        assertTrue(git(repo, "ls-remote", "--tags", "origin").contains("refs/tags/v0.0.1"));
    }
}
