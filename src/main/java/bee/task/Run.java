/*
 * Copyright (C) 2026 The BEE Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package bee.task;

import static bee.TaskOperations.*;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import bee.Fail;
import bee.Platform;
import bee.Task;
import bee.api.Command;
import bee.api.Comment;
import bee.api.Library;
import bee.api.Scope;
import bee.util.Process;
import kiss.Variable;
import psychopath.Directory;
import psychopath.File;
import psychopath.Locator;

/**
 * Runs the project's application. The entry point is resolved by {@link FindMain}, so a project
 * with multiple candidate classes asks the user to select one, and an explicitly configured main
 * class is used as is. The main classes and the runtime dependencies are put on the classpath, and
 * the application runs in the project root with the standard input and output inherited from Bee.
 * The {@code create} command generates a launcher for the current platform without creating a JAR.
 * On Windows it is a shortcut named after the main class which stores the complete Java command line
 * and starts the compiled classes with {@code javaw.exe}, so the standard output is not visible.
 */
public interface Run extends Task<Run.Config> {

    /**
     * Compiles the project and runs the main class.
     */
    @Command(value = "Run the application.", defaults = true)
    default void run() {
        require(Compile::source);

        Variable<String> main = require(FindMain::main);
        if (main.isAbsent()) {
            throw new Fail("Main class is not found.");
        }

        Config conf = config();

        List<String> command = new ArrayList();
        command.add(java(conf));
        command.addAll(conf.params);
        command.add("-cp");
        command.add(classpath());
        command.add(main.get());
        command.addAll(conf.args);

        int exit = Process.with().verbose().workingDirectory(project().getRoot()).run(command);

        if (exit != 0) {
            throw new Fail("The application exited with code [" + exit + "].");
        }
    }

    /**
     * Create the launcher which runs the compiled application. On Windows a shortcut named after
     * the lowercased simple main class is generated and starts the application with
     * {@code javaw.exe}, so no console window is shown and no JAR is created. The complete Java
     * command line is stored in the shortcut. On the other platforms a shell script is generated.
     *
     * @return The created launcher.
     */
    @Command("Create the launcher which runs the application.")
    default File create() {
        Directory root = project().getRoot().absolutize();

        if (Platform.isWindows()) {
            require(Compile::source);

            Variable<String> main = require(FindMain::main);
            if (main.isAbsent()) {
                throw new Fail("Main class is not found.");
            }

            Config conf = config();
            File javaw = javaHome(conf).file("bin/javaw.exe");
            if (javaw.isAbsent()) {
                throw new Fail("javaw is not found.").solve("Configure the JDK used to run the application.");
            }

            String mainClass = main.get();
            String name = mainClass.substring(mainClass.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
            File link = root.file(name + ".lnk");

            String arguments = launcherArguments(mainClass, conf);
            if (30000 < arguments.length()) {
                throw new Fail("The launcher command line is too long.").solve("Reduce the number of runtime dependencies.");
            }

            createShortcut(link, javaw, arguments);
            return link;
        } else {
            File script = root.file("run.sh");
            String bee = Platform.Bee.path();

            makeFile(script, """
                    #!/bin/sh
                    cd "$(dirname "$0")" || exit 1
                    if [ -x ./bee ]; then
                        exec ./bee run "$@"
                    elif [ -x "{{bee}}" ]; then
                        exec "{{bee}}" run "$@"
                    else
                        exec bee run "$@"
                    fi
                    """.replace("{{bee}}", bee));

            // Make the generated script executable on the current platform.
            script.asJavaFile().setExecutable(true);
            return script;
        }
    }

    /**
     * Build the complete Java launcher command line.
     *
     * @param main The main class name.
     * @param conf The task configuration.
     * @return The command line arguments.
     */
    private String launcherArguments(String main, Config conf) {
        List<String> arguments = new ArrayList();
        arguments.addAll(conf.params);
        arguments.add("-classpath");
        arguments.add(classpath());
        arguments.add(main);
        arguments.addAll(conf.args);

        StringBuilder command = new StringBuilder();
        for (String argument : arguments) {
            if (command.length() != 0) {
                command.append(' ');
            }
            command.append(quoteArgument(argument));
        }
        return command.toString();
    }

    /**
     * Quote a value according to the Windows command line parsing rules.
     *
     * @param value A raw value.
     * @return The quoted value.
     */
    private String quoteArgument(String value) {
        if (!value.isEmpty() && value.indexOf(' ') == -1 && value.indexOf('\t') == -1 && value.indexOf('"') == -1) {
            return value;
        }

        StringBuilder builder = new StringBuilder("\"");
        int backslashes = 0;

        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);

            if (c == '\\') {
                backslashes++;
            } else if (c == '"') {
                builder.append("\\".repeat(backslashes * 2 + 1)).append('"');
                backslashes = 0;
            } else {
                builder.append("\\".repeat(backslashes)).append(c);
                backslashes = 0;
            }
        }
        builder.append("\\".repeat(backslashes * 2)).append('"');
        return builder.toString();
    }

    /**
     * Create a Windows shortcut which starts the application with {@code javaw.exe}.
     *
     * @param link The shortcut file.
     * @param javaw The javaw executable.
     * @param arguments The complete command line arguments.
     */
    private void createShortcut(File link, File javaw, String arguments) {
        // Remove the old shortcut so that a failed creation is detected reliably.
        link.delete();

        File source = Locator.temporaryFile("Shortcut.cs");
        File script = Locator.temporaryFile("shortcut.ps1");

        // Windows Script Host truncates the Arguments property to 1023 characters, so the
        // shortcut is created through the Unicode IShellLinkW interface. The complete command
        // line is then stored in the shortcut without an argument file.
        String content = """
                $ErrorActionPreference = 'Stop'
                Add-Type -Path %s
                $arguments = @'
                %s
                '@
                [Shortcut]::Create(%s, %s, $arguments, %s, %s)
                """.formatted(ps(source.path()), arguments, ps(link.path()), ps(javaw.path()),
                        ps(project().getRoot().absolutize().path()), ps("Run " + project().getProduct()));

        source.text(StandardCharsets.UTF_8, readResource("/bee/launcher/Shortcut.cs").split("\\R", -1));
        script.text(StandardCharsets.UTF_8, ("\uFEFF" + content).split("\\R", -1));

        String output;
        try {
            output = Process.with().read("powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", script.path());
        } finally {
            source.delete();
            script.delete();
        }

        if (link.isAbsent()) {
            throw new Fail("Failed to create the launcher shortcut.").solve(output);
        }
    }

    /**
     * Read a classpath resource as UTF-8.
     *
     * @param path The resource path.
     * @return The resource content.
     */
    private String readResource(String path) {
        try (InputStream input = Run.class.getResourceAsStream(path)) {
            if (input == null) {
                throw new Fail("Launcher resource is not found.").solve(path);
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new Fail("Failed to read the launcher resource.").reason(e);
        }
    }

    /**
     * Quote a value for a PowerShell single-quoted string.
     *
     * @param value A raw value.
     * @return The quoted value.
     */
    private String ps(String value) {
        return "'" + value.replace("'", "''") + "'";
    }

    /**
     * Locate the JDK used to run the application.
     *
     * @param conf The task configuration.
     * @return The JDK directory.
     */
    private Directory javaHome(Config conf) {
        return (conf.java == null ? Platform.JavaHome : conf.java).absolutize();
    }

    /**
     * Locate the java executable which runs the application. The JDK used by Bee is selected by
     * default because the project sources are compiled by it.
     *
     * @param conf The task configuration.
     * @return The java executable path.
     */
    private String java(Config conf) {
        return javaHome(conf).file(Platform.isWindows() ? "bin/java.exe" : "bin/java").path();
    }

    /**
     * Build the classpath which consists of the compiled main classes and the runtime dependencies.
     *
     * @return The classpath string.
     */
    private String classpath() {
        List<String> paths = new ArrayList();
        paths.add(project().getClasses().absolutize().path());

        for (Library library : project().getDependency(Scope.Runtime)) {
            paths.add(library.getLocalJar().path());
        }
        return String.join(java.io.File.pathSeparator, paths);
    }

    /**
     * Configuration for the {@link Run} task.
     */
    public static class Config {

        /**
         * The arguments passed to the main method.
         */
        @Comment("The application arguments.")
        public List<String> args = new ArrayList();

        /**
         * The additional JVM parameters.
         */
        @Comment("The additional JVM parameters for the application.")
        public List<String> params = new ArrayList();

        /**
         * The JVM used to run the application. When absent, the JDK used by Bee is selected.
         */
        @Comment("The application executing JVM.")
        public Directory java;
    }
}
