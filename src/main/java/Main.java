import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    private static Path currentDirectory = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();

    static class Token {
        String value;
        boolean quoted;
        Token(String value, boolean quoted) {
            this.value = value;
            this.quoted = quoted;
        }
    }

    static class Job {
        int id;
        Process process;
        String commandLine;
        Job(int id, Process process, String commandLine) {
            this.id = id;
            this.process = process;
            this.commandLine = commandLine;
        }
    }

    private static List<Job> activeJobs = new ArrayList<>();

    private static String getMarker(Job job) {
        if (activeJobs.isEmpty()) return " ";
        if (activeJobs.get(activeJobs.size() - 1) == job) return "+";
        if (activeJobs.size() > 1 && activeJobs.get(activeJobs.size() - 2) == job) return "-";
        return " ";
    }

    private static void reapJobs() {
        List<Job> doneJobs = new ArrayList<>();
        for (Job job : activeJobs) {
            if (!job.process.isAlive()) {
                doneJobs.add(job);
            }
        }
        
        if (doneJobs.isEmpty()) return;

        doneJobs.sort((j1, j2) -> Integer.compare(j1.id, j2.id));
        for (Job job : doneJobs) {
            String marker = getMarker(job);
            String doneCmd = job.commandLine.endsWith(" &") ? job.commandLine.substring(0, job.commandLine.length() - 2) : job.commandLine;
            System.out.println("[" + job.id + "]" + marker + "  Done                 " + doneCmd);
        }
        activeJobs.removeAll(doneJobs);
    }

    private static int getNextJobId() {
        int id = 1;
        while (true) {
            boolean found = false;
            for (Job j : activeJobs) {
                if (j.id == id) { found = true; break; }
            }
            if (!found) return id;
            id++;
        }
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            reapJobs();
            System.out.print("$ ");

            if (!scanner.hasNextLine()) {
                break;
            }

            String input = scanner.nextLine().trim();
            if (input.isEmpty()) {
                continue;
            }

            List<Token> tokens = tokenize(input);
            if (tokens.isEmpty()) {
                continue;
            }

            boolean isBackground = false;
            if (!tokens.get(tokens.size() - 1).quoted && tokens.get(tokens.size() - 1).value.equals("&")) {
                isBackground = true;
                tokens.remove(tokens.size() - 1);
            }

            if (tokens.isEmpty()) {
                continue;
            }

            List<List<Token>> pipeline = new ArrayList<>();
            List<Token> currentStage = new ArrayList<>();
            for (Token t : tokens) {
                if (!t.quoted && t.value.equals("|")) {
                    pipeline.add(currentStage);
                    currentStage = new ArrayList<>();
                } else {
                    currentStage.add(t);
                }
            }
            pipeline.add(currentStage);

            if (pipeline.size() > 1) {
                List<ProcessBuilder> pbs = new ArrayList<>();
                for (int i = 0; i < pipeline.size(); i++) {
                    List<Token> stageTokens = pipeline.get(i);
                    String stageStdoutFile = null;
                    String stageStderrFile = null;
                    boolean stageAppendStdout = false;
                    boolean stageAppendStderr = false;
                    
                    List<String> commandTokens = new ArrayList<>();
                    for (int j = 0; j < stageTokens.size(); j++) {
                        Token t = stageTokens.get(j);
                        if (!t.quoted && (t.value.equals(">") || t.value.equals("1>"))) {
                            if (j + 1 < stageTokens.size()) stageStdoutFile = stageTokens.get(++j).value;
                        } else if (!t.quoted && (t.value.equals(">>") || t.value.equals("1>>"))) {
                            if (j + 1 < stageTokens.size()) { stageStdoutFile = stageTokens.get(++j).value; stageAppendStdout = true; }
                        } else if (!t.quoted && t.value.equals("2>")) {
                            if (j + 1 < stageTokens.size()) stageStderrFile = stageTokens.get(++j).value;
                        } else if (!t.quoted && t.value.equals("2>>")) {
                            if (j + 1 < stageTokens.size()) { stageStderrFile = stageTokens.get(++j).value; stageAppendStderr = true; }
                        } else {
                            commandTokens.add(t.value);
                        }
                    }

                    if (commandTokens.isEmpty()) continue;

                    String command = commandTokens.get(0);
                    ProcessBuilder pb;
                    if (isBuiltin(command)) {
                        StringBuilder script = new StringBuilder();
                        for (String ct : commandTokens) {
                            if (script.length() > 0) script.append(" ");
                            script.append(shellQuote(ct));
                        }
                        pb = new ProcessBuilder("/bin/bash", "-c", script.toString());
                    } else {
                        String executable = findInPath(command);
                        if (executable == null) {
                            StringBuilder script = new StringBuilder("exec -a ");
                            script.append(shellQuote(commandTokens.get(0))).append(" ").append(shellQuote(commandTokens.get(0)));
                            for (int j = 1; j < commandTokens.size(); j++) {
                                script.append(" ").append(shellQuote(commandTokens.get(j)));
                            }
                            pb = new ProcessBuilder("/bin/bash", "-c", script.toString());
                        } else {
                            StringBuilder script = new StringBuilder("exec -a ");
                            script.append(shellQuote(commandTokens.get(0))).append(" ").append(shellQuote(executable));
                            for (int j = 1; j < commandTokens.size(); j++) {
                                script.append(" ").append(shellQuote(commandTokens.get(j)));
                            }
                            pb = new ProcessBuilder("/bin/bash", "-c", script.toString());
                        }
                    }
                    pb.directory(currentDirectory.toFile());
                    
                    if (i == pipeline.size() - 1) {
                        if (stageStdoutFile != null) {
                            pb.redirectOutput(stageAppendStdout ? ProcessBuilder.Redirect.appendTo(new java.io.File(stageStdoutFile)) 
                                                                : ProcessBuilder.Redirect.to(new java.io.File(stageStdoutFile)));
                        } else {
                            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        }
                    }
                    
                    if (stageStderrFile != null) {
                        pb.redirectError(stageAppendStderr ? ProcessBuilder.Redirect.appendTo(new java.io.File(stageStderrFile)) 
                                                           : ProcessBuilder.Redirect.to(new java.io.File(stageStderrFile)));
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }
                    
                    pbs.add(pb);
                }
                
                List<Process> processes = ProcessBuilder.startPipeline(pbs);
                Process lastProcess = processes.get(processes.size() - 1);
                
                if (isBackground) {
                    int jobId = getNextJobId();
                    activeJobs.add(new Job(jobId, lastProcess, input));
                    System.out.println("[" + jobId + "] " + lastProcess.pid());
                } else {
                    for (Process p : processes) {
                        p.waitFor();
                    }
                }
                continue;
            }

            tokens = pipeline.get(0);

            String stdoutFile = null;
            String stderrFile = null;
            boolean appendStdout = false;
            boolean appendStderr = false;

            List<String> commandTokens = new ArrayList<>();
            for (int i = 0; i < tokens.size(); i++) {
                Token t = tokens.get(i);
                if (!t.quoted && (t.value.equals(">") || t.value.equals("1>"))) {
                    if (i + 1 < tokens.size()) stdoutFile = tokens.get(++i).value;
                } else if (!t.quoted && (t.value.equals(">>") || t.value.equals("1>>"))) {
                    if (i + 1 < tokens.size()) { stdoutFile = tokens.get(++i).value; appendStdout = true; }
                } else if (!t.quoted && t.value.equals("2>")) {
                    if (i + 1 < tokens.size()) stderrFile = tokens.get(++i).value;
                } else if (!t.quoted && t.value.equals("2>>")) {
                    if (i + 1 < tokens.size()) { stderrFile = tokens.get(++i).value; appendStderr = true; }
                } else {
                    commandTokens.add(t.value);
                }
            }

            if (commandTokens.isEmpty()) continue;
            String command = commandTokens.get(0);

            java.io.PrintStream originalOut = System.out;
            java.io.PrintStream originalErr = System.err;
            java.io.PrintStream out = System.out;
            java.io.PrintStream err = System.err;

            try {
                if (stdoutFile != null) {
                    out = new java.io.PrintStream(new java.io.FileOutputStream(stdoutFile, appendStdout));
                    System.setOut(out);
                }
                if (stderrFile != null) {
                    err = new java.io.PrintStream(new java.io.FileOutputStream(stderrFile, appendStderr));
                    System.setErr(err);
                }

                if (command.equals("exit")) {
                    break;
                }

                if (command.equals("jobs")) {
                    List<Job> sortedJobs = new ArrayList<>(activeJobs);
                    sortedJobs.sort((j1, j2) -> Integer.compare(j1.id, j2.id));
                    List<Job> doneJobs = new ArrayList<>();
                    for (Job job : sortedJobs) {
                        String marker = getMarker(job);
                        if (job.process.isAlive()) {
                            System.out.println("[" + job.id + "]" + marker + "  Running                 " + job.commandLine);
                        } else {
                            String doneCmd = job.commandLine.endsWith(" &") ? job.commandLine.substring(0, job.commandLine.length() - 2) : job.commandLine;
                            System.out.println("[" + job.id + "]" + marker + "  Done                 " + doneCmd);
                            doneJobs.add(job);
                        }
                    }
                    activeJobs.removeAll(doneJobs);
                    continue;
                }

                if (command.equals("echo")) {
                    if (commandTokens.size() == 1) {
                        System.out.println();
                    } else {
                        System.out.println(String.join(" ", commandTokens.subList(1, commandTokens.size())));
                    }
                    continue;
                }

                if (command.equals("type")) {
                    String arg = commandTokens.size() > 1 ? commandTokens.get(1) : "";
                    if (isBuiltin(arg)) {
                        System.out.println(arg + " is a shell builtin");
                    } else {
                        String path = findInPath(arg);
                        if (path != null) {
                            System.out.println(arg + " is " + path);
                        } else {
                            System.out.println(arg + ": not found");
                        }
                    }
                    continue;
                }

                if (command.equals("pwd")) {
                    System.out.println(currentDirectory.toString());
                    continue;
                }

                if (command.equals("cd")) {
                    String pathArg = commandTokens.size() > 1 ? commandTokens.get(1) : "";
                    Path target = resolvePath(pathArg).normalize().toAbsolutePath();
                    if (!Files.isDirectory(target)) {
                        System.out.println("cd: " + pathArg + ": No such file or directory");
                        continue;
                    }
                    currentDirectory = target;
                    continue;
                }

                String executable = findInPath(command);
                if (executable == null) {
                    originalOut.println(command + ": command not found");
                    continue;
                }

                Process process = runExternalProgram(executable, commandTokens, stdoutFile, appendStdout, stderrFile, appendStderr, isBackground);
                
                if (isBackground) {
                    int jobId = getNextJobId();
                    activeJobs.add(new Job(jobId, process, String.join(" ", commandTokens) + " &"));
                    System.out.println("[" + jobId + "] " + process.pid());
                }

            } finally {
                if (out != originalOut) {
                    out.close();
                    System.setOut(originalOut);
                }
                if (err != originalErr) {
                    err.close();
                    System.setErr(originalErr);
                }
            }
        }
    }

    // Tokenizer: splits input into words while honoring quotes and backslash escapes.
    //
    // Rules:
    // - Outside quotes, whitespace separates arguments.
    // - Outside quotes, backslash escapes the next character (e.g. hello\ world -> one argument).
    // - Single quotes: everything inside is literal; quotes are removed from the result.
    // - Double quotes: keep spaces inside as part of one argument; quotes are removed.
    // - Inside double quotes, backslash only escapes " and \.
    private static List<Token> tokenize(String input) {
        List<Token> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;
        boolean escape = false;
        boolean quoted = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (escape) {
                current.append(c);
                escape = false;
                quoted = true;
                continue;
            }

            if (inSingleQuote) {
                if (c == '\'') {
                    inSingleQuote = false;
                } else {
                    current.append(c);
                }
                quoted = true;
                continue;
            }

            if (inDoubleQuote) {
                if (c == '\\') {
                    if (i + 1 < input.length()) {
                        char next = input.charAt(i + 1);
                        // Inside double quotes, backslash only escapes a few special characters.
                        if (next == '"' || next == '\\' || next == '$' || next == '`') {
                            current.append(next);
                            i++;
                        } else if (next == '\n') {
                            i++; // Line continuation: remove backslash and newline.
                        } else {
                            current.append(c); // Keep the backslash literally.
                        }
                    } else {
                        current.append(c);
                    }
                } else if (c == '"') {
                    inDoubleQuote = false;
                } else {
                    current.append(c);
                }
                quoted = true;
                continue;
            }

            if (c == '\\') {
                escape = true;
            } else if (c == '\'') {
                inSingleQuote = true;
                quoted = true;
            } else if (c == '"') {
                inDoubleQuote = true;
                quoted = true;
            } else if (c == '&' && !inSingleQuote && !inDoubleQuote && !escape) {
                if (current.length() > 0) {
                    tokens.add(new Token(current.toString(), quoted));
                    current.setLength(0);
                    quoted = false;
                }
                tokens.add(new Token("&", false));
            } else if (c == '|' && !inSingleQuote && !inDoubleQuote && !escape) {
                if (current.length() > 0) {
                    tokens.add(new Token(current.toString(), quoted));
                    current.setLength(0);
                    quoted = false;
                }
                tokens.add(new Token("|", false));
            } else if (c == '>' && !inSingleQuote && !inDoubleQuote && !escape) {
                if (current.length() > 0) {
                    String curStr = current.toString();
                    if (!quoted && (curStr.equals("1") || curStr.equals("2"))) {
                        // Keep it in current as it's part of the redirection operator
                    } else {
                        tokens.add(new Token(curStr, quoted));
                        current.setLength(0);
                        quoted = false;
                    }
                }
                current.append(c);
                if (i + 1 < input.length() && input.charAt(i + 1) == '>') {
                    current.append('>');
                    i++;
                }
                tokens.add(new Token(current.toString(), false));
                current.setLength(0);
                quoted = false;
            } else if (Character.isWhitespace(c)) {
                if (current.length() > 0 || quoted) {
                    tokens.add(new Token(current.toString(), quoted));
                    current.setLength(0);
                    quoted = false;
                }
            } else {
                current.append(c);
            }
        }

        if (current.length() > 0 || quoted) {
            tokens.add(new Token(current.toString(), quoted));
        }

        return tokens;
    }

    private static Process runExternalProgram(String executable, List<String> tokens,
                                           String stdoutFile, boolean appendStdout,
                                           String stderrFile, boolean appendStderr,
                                           boolean isBackground) throws Exception {
        StringBuilder script = new StringBuilder("exec -a ");
        script.append(shellQuote(tokens.get(0))).append(" ").append(shellQuote(executable));
        for (int i = 1; i < tokens.size(); i++) {
            script.append(" ").append(shellQuote(tokens.get(i)));
        }

        ProcessBuilder pb = new ProcessBuilder("/bin/bash", "-c", script.toString());
        pb.directory(currentDirectory.toFile());
        
        if (stdoutFile != null) {
            pb.redirectOutput(appendStdout ? ProcessBuilder.Redirect.appendTo(new java.io.File(stdoutFile)) 
                                           : ProcessBuilder.Redirect.to(new java.io.File(stdoutFile)));
        } else {
            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        }

        if (stderrFile != null) {
            pb.redirectError(appendStderr ? ProcessBuilder.Redirect.appendTo(new java.io.File(stderrFile)) 
                                          : ProcessBuilder.Redirect.to(new java.io.File(stderrFile)));
        } else {
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        }
        
        pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
        Process process = pb.start();
        if (!isBackground) {
            process.waitFor();
        }
        return process;
    }

    private static String shellQuote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

    private static Path resolvePath(String pathArg) {
        if (pathArg.equals("~")) {
            return Path.of(getHome());
        }
        if (pathArg.startsWith("~/")) {
            return Path.of(getHome()).resolve(pathArg.substring(2));
        }
        if (pathArg.startsWith("/")) {
            return Path.of(pathArg);
        }
        return currentDirectory.resolve(pathArg);
    }

    private static String getHome() {
        String home = System.getenv("HOME");
        if (home == null) {
            home = System.getProperty("user.home");
        }
        return home;
    }

    private static boolean isBuiltin(String name) {
        return name.equals("echo") || name.equals("exit") || name.equals("type")
                || name.equals("pwd") || name.equals("cd") || name.equals("jobs");
    }

    private static String findInPath(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) {
            return null;
        }

        for (String dir : pathEnv.split(":")) {
            Path candidate = Path.of(dir, command);
            if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                return candidate.toString();
            }
        }

        return null;
    }
}