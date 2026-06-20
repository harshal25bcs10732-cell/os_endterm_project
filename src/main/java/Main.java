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

        // Save original streams
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;

        while (true) {
            // Always reset standard streams at the start of loop iteration
            System.setOut(originalOut);
            System.setErr(originalErr);
            System.out.print("$ ");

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

            // --- REDIRECTION PARSING ---
            String stdoutRedirectFile = null;
            String stderrRedirectFile = null;
            int redirectIndex = -1;

            for (int i = 0; i < tokenList.size(); i++) {
                String token = tokenList.get(i);
                if (token.equals(">") || token.equals("1>")) {
                    if (i + 1 < tokenList.size()) {
                        stdoutRedirectFile = tokenList.get(i + 1);
                        redirectIndex = i;
                        break;
                    }
                } else if (token.equals("2>")) {
                    if (i + 1 < tokenList.size()) {
                        stderrRedirectFile = tokenList.get(i + 1);
                        redirectIndex = i;
                        break;
                    }
                }
            }

            // Separate execution parameters from redirection syntax
            List<String> cmdTokens = new ArrayList<>(tokenList);
            if (redirectIndex != -1) {
                cmdTokens.remove(redirectIndex + 1);
                cmdTokens.remove(redirectIndex);
            }

            String[] parts = cmdTokens.toArray(new String[0]);
            String command = parts[0];

            // --- SETUP STREAM OVERRIDES FOR BUILTINS ---
            if (stdoutRedirectFile != null && BUILTINS.contains(command)) {
                File file = new File(stdoutRedirectFile);
                File parent = file.getParentFile();
                if (parent != null) parent.mkdirs();
                System.setOut(new PrintStream(file));
            }
            if (stderrRedirectFile != null && BUILTINS.contains(command)) {
                File file = new File(stderrRedirectFile);
                File parent = file.getParentFile();
                if (parent != null) parent.mkdirs();
                System.setErr(new PrintStream(file));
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
                closeRedirectedStreams(originalOut, originalErr);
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
                closeRedirectedStreams(originalOut, originalErr);
                continue;
            }

            if (command.equals("pwd")) {
                System.out.println(currentDir);
                closeRedirectedStreams(originalOut, originalErr);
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
                        // Structural Error sent via System.err for redirection containment
                        System.err.println("cd: " + parts[1] + ": No such file or directory");
                    }
                }
                closeRedirectedStreams(originalOut, originalErr);
                continue;
            }

            // Not a builtin -- check if it's an executable in PATH
            String fullPath = findExecutable(command);
            if (fullPath != null) {
                try {
                    ProcessBuilder pb = new ProcessBuilder(parts);
                    pb.directory(new File(currentDir));
                    
                    // Handle output routing for child processes
                    if (stdoutRedirectFile != null) {
                        File file = new File(stdoutRedirectFile);
                        File parent = file.getParentFile();
                        if (parent != null) parent.mkdirs();
                        pb.redirectOutput(file);
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }

                    // Handle error routing for child processes
                    if (stderrRedirectFile != null) {
                        File file = new File(stderrRedirectFile);
                        File parent = file.getParentFile();
                        if (parent != null) parent.mkdirs();
                        pb.redirectError(file);
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }

                    Process process = pb.start();
                    process.waitFor();
                } catch (Exception e) {
                    System.err.println(command + ": command not found");
                }
                closeRedirectedStreams(originalOut, originalErr);
                continue;
            }

            // Treat command as invalid
            System.err.println(command + ": command not found");
            closeRedirectedStreams(originalOut, originalErr);
        }
    }

    private static void closeRedirectedStreams(PrintStream originalOut, PrintStream originalErr) {
        if (System.out != originalOut) {
            System.out.close();
            System.setOut(originalOut);
        }
        if (System.err != originalErr) {
            System.err.close();
            System.setErr(originalErr);
        }
    }
}