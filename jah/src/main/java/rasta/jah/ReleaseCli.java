package rasta.jah;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Command line for {@code jah release}, argparse-compatible with the reference
 * release script: same commands, flags, prompts, outputs, and exit codes.
 */
public final class ReleaseCli {

    private static final String PROGRAM = "jah release";

    private ReleaseCli() {
    }

    public static int run(String[] args, Path cwd, Map<String, String> env,
            InputStream in, PrintStream out, PrintStream err) {
        if (args.length == 0) {
            return usageError(err, "the following arguments are required: COMMAND");
        }
        String command = args[0];
        if (command.equals("-h") || command.equals("--help")) {
            out.print(topHelp());
            out.flush();
            return 0;
        }
        if (command.startsWith("-")) {
            return usageError(err, "unrecognized arguments: " + command);
        }
        if (command.equals("major") || command.equals("minor") || command.equals("patch")) {
            return runIncrement(command, Arrays.copyOfRange(args, 1, args.length), cwd, env, in, out, err);
        }
        if (command.equals("version") || command.equals("list")) {
            List<String> rest = Arrays.asList(args).subList(1, args.length);
            if (containsHelp(rest)) {
                out.print(command.equals("version") ? versionHelp() : listHelp());
                out.flush();
                return 0;
            }
            if (!rest.isEmpty()) {
                return usageError(err, "unrecognized arguments: " + String.join(" ", rest));
            }
            return execute(command, false, null, cwd, env, in, out, err);
        }
        if (command.equals("ci")) {
            return runCi(Arrays.copyOfRange(args, 1, args.length), cwd, env, in, out, err);
        }
        return usageError(err, "argument COMMAND: invalid choice: '" + command
                + "' (choose from 'major', 'minor', 'patch', 'version', 'list', 'ci')");
    }

    private static int runIncrement(String command, String[] rest, Path cwd, Map<String, String> env,
            InputStream in, PrintStream out, PrintStream err) {
        for (String arg : rest) {
            if (arg.equals("-h") || arg.equals("--help")) {
                out.print(incrementHelp(command));
                out.flush();
                return 0;
            }
        }
        boolean push = false;
        for (String arg : rest) {
            if (arg.equals("--push") || arg.equals("-y") || arg.equals("--yes")) {
                push = true;
            } else {
                return usageError(err, "unrecognized arguments: " + arg);
            }
        }
        return execute(command, push, null, cwd, env, in, out, err);
    }

    private static int runCi(String[] rest, Path cwd, Map<String, String> env,
            InputStream in, PrintStream out, PrintStream err) {
        if (rest.length == 0) {
            return usageError(err, "the following arguments are required: STAGE");
        }
        for (String arg : rest) {
            if (arg.equals("-h") || arg.equals("--help")) {
                if (rest[0].equals("-h") || rest[0].equals("--help")) {
                    out.print(ciHelp());
                } else if (ciStages().contains(rest[0])) {
                    out.print(ciStageHelp(rest[0]));
                } else {
                    out.print(ciHelp());
                }
                out.flush();
                return 0;
            }
        }
        String stage = rest[0];
        if (!ciStages().contains(stage)) {
            return usageError(err, "argument STAGE: invalid choice: '" + stage
                    + "' (choose from 'major', 'minor', 'patch', 'prepare', 'publish', 'cleanup')");
        }
        if (rest.length > 1) {
            return usageError(err, "unrecognized arguments: "
                    + String.join(" ", Arrays.copyOfRange(rest, 1, rest.length)));
        }
        return execute("ci", false, stage, cwd, env, in, out, err);
    }

    private static Set<String> ciStages() {
        return Set.of("major", "minor", "patch", "prepare", "publish", "cleanup");
    }

    private static boolean containsHelp(List<String> args) {
        return args.contains("-h") || args.contains("--help");
    }

    private static int execute(String command, boolean push, String ciCommand, Path cwd,
            Map<String, String> env, InputStream in, PrintStream out, PrintStream err) {
        try {
            new Release(cwd, env, in, out, err).execute(command, push, ciCommand);
            return 0;
        } catch (IOException | RuntimeException e) {
            err.println(e.getMessage() == null ? e.toString() : e.getMessage());
            return 1;
        }
    }

    private static int usageError(PrintStream err, String message) {
        err.println("usage: " + PROGRAM + " [-h] COMMAND ...");
        err.println(PROGRAM + ": error: " + message);
        return 2;
    }

    private static String topHelp() {
        return """
                usage: jah release [-h] COMMAND ...

                Prepare and publish semantic releases.

                Release rules:
                  major / minor   Publish a major or minor release from any branch.
                  patch           Publish a patch release from any branch, including the default branch.
                  --push          Atomically push the current branch and version tag.
                                  Print the build URL and follow its single pipeline run.
                  -y / --yes      Same as --push; skip the push prompt, not the commit prompt.

                Requirements:
                  Git. Local releases require a branch checkout.
                  Pending changes are shown with an offer to add and commit all as Release vX.Y.Z.
                  Without --push, ask before publishing. Both prompts default to no.
                  Declining publication cancels the release. Unpublished new tags are rolled back.
                  Only pushing the version tag commits the version; there are no local-only releases.
                  --push also requires authenticated GitHub CLI (gh).
                  version and list read local Git information without contacting GitHub.
                  CI never prompts, stages, or commits; pending files produce a warning only.

                commands:
                  {major,minor,patch,version,list,ci}
                    major               Increment the major version and reset minor and patch to zero.
                    minor               Increment the minor version and reset patch to zero.
                    patch               Increment the patch version on any branch, including master.
                    version             Print the current app version using local tags and HEAD.
                    list                List local release tags in descending version order.
                    ci                  Noninteractive version tagging and pipeline operations.

                options:
                  -h, --help            show this help message and exit

                Examples:
                  jah release minor
                  jah release major --push
                  jah release patch --push
                  jah release version
                  jah release list
                  jah release ci --help
                  jah release ci patch

                Use COMMAND --help for details. RELEASE_REMOTE overrides the default remote, origin.
                """;
    }

    private static String incrementHelp(String command) {
        String desc;
        if (command.equals("major")) {
            desc = "Increment the major version and reset minor and patch to zero.";
        } else if (command.equals("minor")) {
            desc = "Increment the minor version and reset patch to zero.";
        } else {
            desc = "Increment the patch version on any branch, including master.";
        }
        return "usage: " + PROGRAM + " " + command + " [-h] [--push] [-y]\n\n"
                + desc + "\n\n"
                + "Tags synchronize before version selection. Pending changes are shown, then you\n"
                + "are offered git add -A and a commit named Release vX.Y.Z. Declining aborts.\n"
                + "Without --push, ask before publishing; declining cancels the release.\n"
                + "--push / -y / --yes skip the push prompt, but still ask before committing.\n"
                + "Push the current branch and tag together. Version conflicts fail\n"
                + "and roll back the attempt's unpublished tag. Only a pushed tag commits a version.\n"
                + "Each tracked CI run prints its browser URL before waiting. In CI, pending files only\n"
                + "produce a warning: tag the current commit without prompts or commits.\n\n"
                + "options:\n"
                + "  -h, --help           show this help message and exit\n"
                + "  --push, -y, --yes    skip the push prompt; push current branch and tag, then follow CI\n"
                + "                       (still asks before committing)\n";
    }

    private static String versionHelp() {
        return """
                usage: jah release version [-h]

                Print the current app version using local tags and HEAD.

                Print the exact vMAJOR.MINOR.PATCH tag at HEAD, if present.
                Otherwise print vMAJOR.MINOR+COMMIT using the highest local release tag and short HEAD.
                Before the first release, use v0.0+COMMIT. No network access or clean checkout is needed.

                options:
                  -h, --help  show this help message and exit
                """;
    }

    private static String listHelp() {
        return """
                usage: jah release list [-h]

                List local release tags in descending version order.

                List all local vMAJOR.MINOR.PATCH tags, highest version first, one per line.
                Lists cached version tags. Other tags, including release-current, are omitted.
                Reads local Git information only; it does not fetch tags or require a clean checkout.

                options:
                  -h, --help  show this help message and exit
                """;
    }

    private static String ciHelp() {
        return """
                usage: jah release ci [-h] STAGE ...
                Noninteractive version tagging and pipeline operations.

                Run noninteractive release commands.
                Normal local releases use major, minor, or patch instead.
                No CI command prompts, stages files, or commits. Pending files only produce a warning.
                An existing valid version tag on HEAD is reused. Version tags are never moved.

                pipeline stages:
                  {major,minor,patch,prepare,publish,cleanup}
                    major     Prepare the next major release on current HEAD.
                    minor     Prepare the next minor release on current HEAD.
                    patch     Prepare the next patch release on current HEAD.
                    prepare   Select the version for this GitHub event and save a release plan.
                    publish   Publish prepared tags after successful tests.
                    cleanup   Remove this attempt's unpublished local tag after a failed pipeline.

                options:
                  -h, --help  show this help message and exit

                Examples:
                  jah release ci prepare
                  jah release ci patch
                  jah release ci publish
                  jah release ci cleanup
                """;
    }

    private static String ciStageHelp(String stage) {
        return switch (stage) {
            case "major" -> """
                    usage: jah release ci major [-h]

                    Prepare the next major release on current HEAD, resetting minor and patch to zero.
                    Synchronize tags and save a publication plan. Never prompt, stage, or commit files.
                    Pending files produce a warning only. Use ci publish after pipeline success.
                    """;
            case "minor" -> """
                    usage: jah release ci minor [-h]

                    Prepare the next minor release on current HEAD, resetting patch to zero.
                    Synchronize tags and save a publication plan. Never prompt, stage, or commit files.
                    Pending files produce a warning only. Use ci publish after pipeline success.
                    """;
            case "patch" -> """
                    usage: jah release ci patch [-h]

                    Prepare the next patch release on current HEAD, including on master or detached HEAD.
                    Synchronize tags and save a publication plan. Never prompt, stage, or commit files.
                    Pending files produce a warning only. Use ci publish after pipeline success.
                    """;
            case "prepare" -> """
                    usage: jah release ci prepare [-h]

                    Synchronize tags and select the version for this GitHub event.
                    Prepare a local tag when the event calls for a release, and save the publication plan.
                    Pending files produce a warning only: CI never stages or commits; tags identify HEAD.
                    If HEAD already has a valid version tag, use it instead of creating another.
                    Print release/version outputs and append them to GITHUB_OUTPUT when set.
                    Requires GITHUB_ACTIONS=true and the workflow's branch/tag environment variables.
                    """;
            case "publish" -> """
                    usage: jah release ci publish [-h]

                    Publish a saved release plan after the pipeline succeeds.
                    Recheck the remote version, then atomically push the version tag and release-current
                    with optimistic locking. Synchronize tags afterward. Conflicts fail and clean up.
                    Requires GITHUB_ACTIONS=true and PIPELINE_SUCCESS=true.
                    """;
            default -> """
                    usage: jah release ci cleanup [-h]

                    Clean up an unsuccessful prepared release and synchronize tags.
                    Remove only the new local tag owned by this attempt, guarded by its object ID.
                    Preserve remote tags and unrelated local tags. Returns a nonzero exit status
                    because the release failed; the workflow invokes it with || true.
                    """;
        };
    }
}
