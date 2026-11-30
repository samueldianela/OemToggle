package com.example.oemtoggle;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;

final class RootShell {

    static final class Result {
        final int code;
        final String out;

        Result(int code, String out) {
            this.code = code;
            this.out = out;
        }

        boolean ok() {
            return code == 0;
        }
    }

    private RootShell() {
    }

    static Result run(String command, boolean useRoot) {
        String[] commandLine = useRoot
                ? new String[]{"su", "-c", command + " 2>&1"}
                : new String[]{"sh", "-c", command + " 2>&1"};
        Process process = null;
        try {
            process = new ProcessBuilder(commandLine).start();
            String output = readAll(process.getInputStream());
            if (!process.waitFor(20, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return new Result(-1, output + "timeout");
            }
            return new Result(process.exitValue(), output);
        } catch (Exception error) {
            if (process != null) {
                process.destroyForcibly();
            }
            return new Result(-1, String.valueOf(error));
        }
    }

    private static String readAll(java.io.InputStream stream) throws Exception {
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream))) {
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line).append('\n');
            }
        }
        return builder.toString();
    }
}
