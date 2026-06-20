import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    private static Path currentDirectory = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            if (!scanner.hasNextLine()) {
                break;
            }

            String input = scanner.nextLine().trim();
            if (input.isEmpty()) {
                continue;
            }

            List<String> tokens = tokenize(input);
            if (tokens.isEmpty()) {
                continue;
            }

            String command = tokens.get(0);

            if (command.equals("exit")) {
                break;
            }

            if (command.equals("echo")) {
                if (tokens.size() == 1) {
                    System.out.println();
                } else {
                    System.out.println(String.join(" ", tokens.subList(1, tokens.size())));
                }
                continue;
            }

            if (command.equals("type")) {
                String arg = tokens.size() > 1 ? tokens.get(1) : "";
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
                String pathArg = tokens.size() > 1 ? tokens.get(1) : "";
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
                System.out.println(command + ": command not found");
                continue;
            }

            runExternalProgram(executable, tokens);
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
    private static List<String> tokenize(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;
        boolean escape = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (escape) {
                current.append(c);
                escape = false;
                continue;
            }

            if (inSingleQuote) {
                if (c == '\'') {
                    inSingleQuote = false;
                } else {
                    current.append(c);
                }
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
                continue;
            }

            if (c == '\\') {
                escape = true;
            } else if (c == '\'') {
                inSingleQuote = true;
            } else if (c == '"') {
                inDoubleQuote = true;
            } else if (Character.isWhitespace(c)) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }

        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens;
    }

    private static void runExternalProgram(String executable, List<String> tokens) throws Exception {
        StringBuilder script = new StringBuilder("exec -a ");
        script.append(shellQuote(tokens.get(0))).append(" ").append(shellQuote(executable));
        for (int i = 1; i < tokens.size(); i++) {
            script.append(" ").append(shellQuote(tokens.get(i)));
        }

        ProcessBuilder pb = new ProcessBuilder("/bin/bash", "-c", script.toString());
        pb.directory(currentDirectory.toFile());
        pb.inheritIO();
        pb.start().waitFor();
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
                || name.equals("pwd") || name.equals("cd");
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
