import java.nio.file.Files;
import java.nio.file.Path;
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

            String command = input.split(" ", 2)[0];

            if (command.equals("exit")) {
                break;
            }

            if (command.equals("echo")) {
                System.out.println(input.length() > 4 ? input.substring(5) : "");
                continue;
            }

            if (command.equals("type")) {
                String arg = input.length() > 4 ? input.substring(5).trim() : "";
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
                String pathArg = input.length() > 2 ? input.substring(3).trim() : "";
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

            runExternalProgram(executable, input);
        }
    }

    private static void runExternalProgram(String executable, String input) throws Exception {
        String[] parts = input.split("\\s+");
        StringBuilder script = new StringBuilder("exec -a ");
        script.append(parts[0]).append(" ").append(executable);
        for (int i = 1; i < parts.length; i++) {
            script.append(" ").append(parts[i]);
        }

        ProcessBuilder pb = new ProcessBuilder("/bin/bash", "-c", script.toString());
        pb.directory(currentDirectory.toFile());
        pb.inheritIO();
        pb.start().waitFor();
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
