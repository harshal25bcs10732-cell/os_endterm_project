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

            // For now, treat every command as invalid
            String command = input.trim().split("\\s+")[0];
            System.out.println(command + ": command not found");
        }
    }
}