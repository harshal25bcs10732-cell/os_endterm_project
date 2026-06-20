import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            if (!scanner.hasNextLine()) {
                break; // EOF (e.g. input stream closed)
            }

            String input = scanner.nextLine();

            // Skip empty input lines, just reprint the prompt
            if (input.trim().isEmpty()) {
                continue;
            }

            String trimmed = input.trim();
            String[] parts = trimmed.split("\\s+");
            String command = parts[0];

            if (command.equals("exit")) {
                int exitCode = 0;
                if (parts.length > 1) {
                    try {
                        exitCode = Integer.parseInt(parts[1]);
                    } catch (NumberFormatException e) {
                        exitCode = 0;
                    }
                }
                scanner.close();
                System.exit(exitCode);
            }

            // For now, treat every other command as invalid
            System.out.println(command + ": command not found");
        }
    }
}