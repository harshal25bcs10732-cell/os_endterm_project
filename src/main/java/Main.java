import java.io.File;
import java.io.PrintStream;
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
                i++; 
                while (i < n && input.charAt(i) != '\'') {
                    current.append(input.charAt(i));
                    i++;
                }
                i++; 
            } else if (c == '"') {
                inToken = true;
                i++; 
                while (i < n && input.charAt(i) != '"') {
                    char dc = input.charAt(i);
                    if (dc == '\\' && i + 1 < n
                            && (input.charAt(i + 1) == '"' || input.charAt(i + 1) == '\\')) {
                        current.append(input.charAt(i + 1));
                        i += 2;
                    } else {
                        current.append(dc);
                        i++;
                    }
                }
                i++; 
            } else {
                inToken = true;
                while (i < n) {
                    char ch = input.charAt(i);
                    if (Character.isWhitespace(ch) || ch == '\'' || ch == '"') {
                        break;
                    }
                    if (ch == '\\') {
                        i++; 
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

        // Save original system streams
        PrintStream originalOut = System.out;

        while (true) {
            System.setOut(originalOut); // Always reset stdout at the start of loop
            System.out.print("$ "); // Fixed: added .out

            if (!scanner.hasNextLine()) {
                break; 
            }

            String input = scanner.nextLine();

            if (input.trim().isEmpty()) {
                continue;
            }

            List<String> tokenList = tokenize(input);
            if (tokenList.isEmpty()) {
                continue;
            }

            // --- REDIRECTION LOGIC ---
            String redirectFile = null;
            int redirectIndex = -1;

            for (int i = 0; i < tokenList.size(); i++) {
                String token = tokenList.get(i);
                if (token.equals(">") || token.equals("1>")) {
                    if (i + 1 < tokenList.size()) {
                        redirectFile = tokenList.get(i + 1);
                        redirectIndex = i;
                        break; // Stop at first valid redirection operator
                    }
                }
            }

            // If redirection is found, separate the command arguments from the target path
            List<String> cmdTokens = new ArrayList<>(tokenList);
            if (redirectIndex != -1) {
                // Remove the redirection file and operator from execution array
                cmdTokens.remove(redirectIndex + 1);
                cmdTokens.remove(redirectIndex);
            }

            String[] parts = cmdTokens.toArray(new String[0]);
            String command = parts[0];

            // If a builtin is being redirected, temporarily point System.out to the target file
            if (redirectFile != null && BUILTINS.contains(command)) {
                File file = new File(redirectFile);
                // Ensure parent directories exist
                File parent = file.getParentFile();
                if (parent != null) {
                    parent.mkdirs();
                }
                PrintStream fileOut = new PrintStream(file);
                System.setOut(fileOut);
            }

            // --- COMMAND ROUTING ---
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
                closeRedirectedStream(originalOut);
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
                closeRedirectedStream(originalOut);
                continue;
            }

            if (command.equals("pwd")) {
                System.out.println(currentDir);
                closeRedirectedStream(originalOut);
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
                closeRedirectedStream(originalOut);
                continue;
            }

            // Not a builtin -- check if it's an executable in PATH
            String fullPath = findExecutable(command);
            if (fullPath != null) {
                try {
                    ProcessBuilder pb = new ProcessBuilder(parts);
                    pb.directory(new File(currentDir));
                    
                    if (redirectFile != null) {
                        File file = new File(redirectFile);
                        File parent = file.getParentFile();
                        if (parent != null) {
                            parent.mkdirs();
                        }
                        // Redirect stdout to file, but inherit stderr (print directly to terminal)
                        pb.redirectOutput(file);
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    } else {
                        pb.inheritIO();
                    }

                    Process process = pb.start();
                    process.waitFor();
                } catch (Exception e) {
                    System.err.println(command + ": command not found");
                }
                closeRedirectedStream(originalOut);
                continue;
            }

            // For now, treat every other command as invalid
            System.err.println(command + ": command not found");
            closeRedirectedStream(originalOut);
        }
    }

    private static void closeRedirectedStream(PrintStream originalOut) {
        if (System.out != originalOut) {
            System.out.close();
            System.setOut(originalOut);
        }
    }
}