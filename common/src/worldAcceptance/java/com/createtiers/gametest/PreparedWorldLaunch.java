package com.createtiers.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;

/** Capture the actual running JVM, rather than Gradle's incomplete JavaExec command-line view. */
final class PreparedWorldLaunch {
    private static final Set<String> ENVIRONMENT = Set.of("MOD_CLASSES", "MCP_MAPPINGS", "FORGE_SPEC", "MODDEV_CLASSES");

    private PreparedWorldLaunch() {}

    // ProcessHandle omits argv on Windows. Use the current process only and
    // preserve quoted classpaths, empty arguments and @files through native parsing.
    private static String[] windowsArguments(String executable) throws IOException {
        var raw = com.sun.jna.Function.getFunction("kernel32", "GetCommandLineW",
                com.sun.jna.Function.ALT_CONVENTION).invokePointer(new Object[0]);
        if (raw == null) throw new IOException("Missing Windows command line");
        var count = new com.sun.jna.ptr.IntByReference();
        var argv = com.sun.jna.platform.win32.Shell32.INSTANCE.CommandLineToArgvW(
                new com.sun.jna.WString(raw.getWideString(0)), count);
        if (argv == null) throw new IOException("Cannot decode Windows command line");
        try {
            String[] all = argv.getWideStringArray(0, count.getValue());
            if (all.length < 2 || !Files.isSameFile(Path.of(all[0]), Path.of(executable)))
                throw new IOException("Windows Java executable does not match the running process");
            return Arrays.copyOfRange(all, 1, all.length);
        } finally {
            com.sun.jna.platform.win32.Kernel32.INSTANCE.LocalFree(argv);
        }
    }

    static void capture(Path run) throws IOException {
        String configured = System.getProperty("ct.worldAcceptanceLaunchFile");
        if (configured == null) return;
        Path export = Path.of(configured).toAbsolutePath().normalize();
        String filename = export.getFileName().toString();
        if (!export.getParent().equals(run.getParent()) ||
                !Set.of(".prepared-runtime.json", ".prepared-client-runtime.json").contains(filename))
            throw new IOException("Prepared launch export must be inside the disposable shard root");
        // A reused launch inherits the original capture property but must not
        // overwrite the original immutable invocation.
        if (Files.isRegularFile(export)) return;
        var info = ProcessHandle.current().info();
        String executable = info.command().orElseThrow(() -> new IOException("Cannot resolve running Java executable"));
        // Linux ProcessHandle.Info can omit arguments when the launcher exceeds
        // its bounded procfs buffer. /proc/self/cmdline is our own exact argv,
        // with unambiguous NUL delimiters, including loader @argument files.
        Path ownArgv = Path.of("/proc/self/cmdline");
        String[] arguments;
        if (Files.isRegularFile(ownArgv)) {
            String[] argv = new String(Files.readAllBytes(ownArgv), StandardCharsets.UTF_8).split("\\x00");
            arguments = Arrays.copyOfRange(argv, 1, argv.length);
        } else if (java.io.File.separatorChar == '\\') {
            arguments = windowsArguments(executable);
        } else {
            arguments = info.arguments().orElseThrow(() -> new IOException("Cannot inspect running Java arguments"));
        }
        if (!Path.of(executable).isAbsolute() || arguments.length == 0)
            throw new IOException("Incomplete running JVM invocation");
        Path argfiles = Files.createDirectory(export.getParent().resolve(filename.replace(".json", "-args")));
        JsonArray command = new JsonArray();
        command.add(executable);
        for (int index = 0; index < arguments.length; index++) {
            String arg = arguments[index];
            if (arg.startsWith("@") && arg.length() > 1) {
                Path source = Path.of(arg.substring(1));
                if (!source.isAbsolute()) source = run.resolve(source);
                Path snapshot = argfiles.resolve(index + ".args");
                Files.copy(source, snapshot);
                arg = "@" + snapshot.toAbsolutePath();
            }
            command.add(arg);
        }
        JsonObject environment = new JsonObject();
        for (String key : ENVIRONMENT) {
            String value = System.getenv(key);
            if (value != null) environment.addProperty(key, value);
        }
        String target = System.getProperty("ct.worldAcceptanceTarget");
        if (!Set.of("forge-1.20.1", "neoforge-1.21.1").contains(target))
            throw new IOException("Unknown prepared launch target");
        JsonObject result = new JsonObject();
        result.addProperty("schema", 1);
        result.addProperty("target", target);
        result.addProperty("cwd", run.toString());
        result.add("command", command);
        result.add("environment", environment);
        Files.writeString(export, result.toString(), StandardOpenOption.CREATE_NEW);
    }
}
