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
                    System.out.println(arg + ": not found");
                }
                continue;
            }

            System.out.println(command + ": command not found");
        }
    }

    private static boolean isBuiltin(String name) {
        return name.equals("echo") || name.equals("exit") || name.equals("type");
    }
}
