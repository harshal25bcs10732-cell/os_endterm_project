import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;

public class Main {
    private static final List<String> BUILTINS = Arrays.asList("exit", "echo", "type", "pwd", "cd");

    private static String findExecutable(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) {
            return null;
        }
        String[] dirs = pathEnv.split(File.pathSeparator);
        for (String dir : dirs) {
            File file = new File(dir, command);
            if (file.isFile() && file.canExecute()) {
                return file.getPath();
            }
        }
        return null;
    }

    /**
     * Splits a command line into tokens, honoring quote and escape semantics:
     * - Whitespace outside quotes separates tokens (consecutive whitespace collapses).
     * - Inside single quotes, every character (including whitespace) is literal.
     * - Inside double quotes, only \" and \\ are recognized escapes (a backslash
     *   before any other character, e.g. \n or \$, is kept literally as-is;
     *   \$, \`, and \<newline> escapes are deferred to a later stage).
     * - Single quotes have no special meaning inside double quotes, and vice versa.
     * - Outside quotes, a backslash escapes the very next character: that
     *   character is taken literally (even if it's a space, quote, or another
     *   backslash) and the backslash itself is dropped from the output.
     * - Adjacent quoted/unquoted segments with no whitespace between them
     *   concatenate into a single token (handled naturally by only flushing
     *   the current token on whitespace, not after each quoted segment).
     */
    private static List<String> tokenize(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inToken = false;
        int i = 0;
        int n = input.length();

        while (i < n) {
            char c = input.charAt(i);

            if (Character.isWhitespace(c)) {
                if (inToken) {
                    tokens.add(current.toString());
                    current = new StringBuilder();
                    inToken = false;
                }
                i++;
            } else if (c == '\'') {
                inToken = true;
                i++; // skip opening quote
                while (i < n && input.charAt(i) != '\'') {
                    current.append(input.charAt(i));
                    i++;
                }
                i++; // skip closing quote
            } else if (c == '"') {
                inToken = true;
                i++; // skip opening quote
                while (i < n && input.charAt(i) != '"') {
                    char dc = input.charAt(i);
                    if (dc == '\\' && i + 1 < n
                            && (input.charAt(i + 1) == '"' || input.charAt(i + 1) == '\\')) {
                        // Only \" and \\ are special inside double quotes (for now).
                        current.append(input.charAt(i + 1));
                        i += 2;
                    } else {
                        // Backslash before any other character is literal here.
                        current.append(dc);
                        i++;
                    }
                }
                i++; // skip closing quote
            } else {
                inToken = true;
                while (i < n) {
                    char ch = input.charAt(i);
                    if (Character.isWhitespace(ch) || ch == '\'' || ch == '"') {
                        break;
                    }
                    if (ch == '\\') {
                        i++; // skip the backslash itself
                        if (i < n) {
                            current.append(input.charAt(i));
                            i++;
                        }
                    } else {
                        current.append(ch);
                        i++;
                    }
                }
            }
        }

        if (inToken) {
            tokens.add(current.toString());
        }

        return tokens;
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        String currentDir = System.getProperty("user.dir");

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

            List<String> tokenList = tokenize(input);
            if (tokenList.isEmpty()) {
                continue;
            }
            String[] parts = tokenList.toArray(new String[0]);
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

            if (command.equals("echo")) {
                StringBuilder sb = new StringBuilder();
                for (int i = 1; i < parts.length; i++) {
                    if (i > 1) {
                        sb.append(" ");
                    }
                    sb.append(parts[i]);
                }
                System.out.println(sb.toString());
                continue;
            }

            if (command.equals("type")) {
                if (parts.length > 1) {
                    String target = parts[1];
                    if (BUILTINS.contains(target)) {
                        System.out.println(target + " is a shell builtin");
                    } else {
                        String fullPath = findExecutable(target);
                        if (fullPath != null) {
                            System.out.println(target + " is " + fullPath);
                        } else {
                            System.out.println(target + ": not found");
                        }
                    }
                }
                continue;
            }

            if (command.equals("pwd")) {
                System.out.println(currentDir);
                continue;
            }

            if (command.equals("cd")) {
                if (parts.length > 1) {
                    String target = parts[1];

                    if (target.equals("~")) {
                        String home = System.getenv("HOME");
                        target = (home != null) ? home : target;
                    } else if (target.startsWith("~/")) {
                        String home = System.getenv("HOME");
                        if (home != null) {
                            target = home + target.substring(1);
                        }
                    }

                    File dir;
                    if (target.startsWith("/")) {
                        dir = new File(target);
                    } else {
                        dir = new File(currentDir, target);
                    }
                    if (dir.isDirectory()) {
                        currentDir = dir.getCanonicalPath();
                    } else {
                        System.out.println("cd: " + parts[1] + ": No such file or directory");
                    }
                }
                continue;
            }

            // Not a builtin -- check if it's an executable in PATH
            String fullPath = findExecutable(command);
            if (fullPath != null) {
                try {
                    ProcessBuilder pb = new ProcessBuilder(parts);
                    pb.directory(new File(currentDir));
                    pb.inheritIO();
                    Process process = pb.start();
                    process.waitFor();
                } catch (Exception e) {
                    System.out.println(command + ": command not found");
                }
                continue;
            }

            // For now, treat every other command as invalid
            System.out.println(command + ": command not found");
        }
    }
}