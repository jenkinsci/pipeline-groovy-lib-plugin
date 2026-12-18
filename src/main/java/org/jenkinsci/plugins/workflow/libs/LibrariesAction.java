/*
 * The MIT License
 *
 * Copyright 2016 CloudBees, Inc.
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
 * THE SOFTWARE.
 */

package org.jenkinsci.plugins.workflow.libs;

import edu.umd.cs.findbugs.annotations.NonNull;
import hudson.EnvVars;
import hudson.Extension;
import hudson.model.EnvironmentContributor;
import hudson.model.InvisibleAction;
import hudson.model.Run;
import hudson.model.TaskListener;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import jenkins.util.SystemProperties;
import org.kohsuke.stapler.export.Exported;
import org.kohsuke.stapler.export.ExportedBean;

/**
 * A run action recording libraries used in a given build.
 */
@ExportedBean
public class LibrariesAction extends InvisibleAction {

    private static final Pattern NON_POSIX_ENV_VAR_CHARS = Pattern.compile("[^a-zA-Z0-9_]");
    private static final ThreadLocal<Integer> LEGACY_SCM_INTERPOLATION_DEPTH = new ThreadLocal<>();

    interface Scope extends AutoCloseable {
        @Override
        void close();
    }

    static Scope withLegacyEnvVars() {
        Integer depth = LEGACY_SCM_INTERPOLATION_DEPTH.get();
        LEGACY_SCM_INTERPOLATION_DEPTH.set((depth != null ? depth : 0) + 1);
        AtomicBoolean closed = new AtomicBoolean();
        return () -> {
            if (closed.compareAndSet(false, true)) {
                int remaining = LEGACY_SCM_INTERPOLATION_DEPTH.get() - 1;
                if (remaining == 0) {
                    LEGACY_SCM_INTERPOLATION_DEPTH.remove();
                } else {
                    LEGACY_SCM_INTERPOLATION_DEPTH.set(remaining);
                }
            }
        };
    }

    static String envVarName(@NonNull String libraryName) {
        return "library_" + NON_POSIX_ENV_VAR_CHARS.matcher(libraryName).replaceAll("_") + "_version";
    }

    private final List<LibraryRecord> libraries;

    LibrariesAction(List<LibraryRecord> libraries) {
        this.libraries = libraries;
    }

    /**
     * A list of libraries in use.
     */
    @Exported
    public List<LibraryRecord> getLibraries() {
        return Collections.unmodifiableList(libraries);
    }

    @Extension public static class LibraryEnvironment extends EnvironmentContributor {

        @SuppressWarnings("rawtypes")
        @Override public void buildEnvironmentFor(Run r, EnvVars envs, TaskListener listener) throws IOException, InterruptedException {
            LibrariesAction action = r.getAction(LibrariesAction.class);
            if (action != null) {
                boolean includeLegacy = LEGACY_SCM_INTERPOLATION_DEPTH.get() != null
                        || SystemProperties.getBoolean(LibrariesAction.class.getName() + ".LEGACY_ENV_VARS");
                for (LibraryRecord library : action.libraries) {
                    envs.put(envVarName(library.name), library.version);
                    if (includeLegacy) {
                        envs.put("library." + library.name + ".version", library.version);
                    }
                }
            }
        }

    }

}
