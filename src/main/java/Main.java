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

            System.out.println(command + ": command not found");
        }
    }
}
