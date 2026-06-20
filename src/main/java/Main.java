import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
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
                System.out.println(System.getProperty("user.dir"));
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
        List<String> cmd = new ArrayList<>();
        cmd.add(parts[0]);
        for (int i = 1; i < parts.length; i++) {
            cmd.add(parts[i]);
        }

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(Path.of(executable).getParent().toFile());
        pb.inheritIO();
        pb.start().waitFor();
    }

    private static boolean isBuiltin(String name) {
        return name.equals("echo") || name.equals("exit") || name.equals("type") || name.equals("pwd");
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
