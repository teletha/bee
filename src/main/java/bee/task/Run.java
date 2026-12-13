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

import java.util.ArrayList;
import java.util.List;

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

/**
 * Runs the project's application. The entry point is resolved by {@link FindMain}, so a project
 * with multiple candidate classes asks the user to select one, and an explicitly configured main
 * class is used as is. The main classes and the runtime dependencies are put on the classpath, and
 * the application runs in the project root with the standard input and output inherited from Bee.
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

        int exit = Process.with()
                .inheritIO()
                .verbose()
                .workingDirectory(project().getRoot())
                .run(command);

        if (exit != 0) {
            throw new Fail("The application exited with code [" + exit + "].");
        }
    }

    /**
     * Locate the java executable which runs the application. The JDK used by Bee is selected by
     * default because the project sources are compiled by it.
     *
     * @param conf The task configuration.
     * @return The java executable path.
     */
    private String java(Config conf) {
        Directory jdk = conf.java == null ? Platform.JavaHome : conf.java;

        return jdk.file(Platform.isWindows() ? "bin/java.exe" : "bin/java").path();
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
