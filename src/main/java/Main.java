import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Scanner;

public class Main {
    private static final List<String> BUILTINS = Arrays.asList("exit", "echo", "type", "pwd", "cd", "jobs");
    private static int jobCounter = 0;
    private static final List<Job> activeJobs = new ArrayList<>();

    private static class Job {
        int id;
        long pid;
        String command;
        String status;
        Process process;

        public Job(int id, long pid, String command, Process process) {
            this.id = id;
            this.pid = pid;
            this.command = command;
            this.status = "Running";
            this.process = process;
        }
    }

    // Centered helper logic to check, print, and reap completed background tasks
    private static void reapCompletedJobs() {
        int totalJobs = activeJobs.size();
        Iterator<Job> iterator = activeJobs.iterator();
        int index = 0;

        while (iterator.hasNext()) {
            Job job = iterator.next();
            
            // Check if a running background process has exited
            if (job.status.equals("Running") && !job.process.isAlive()) {
                job.status = "Done";
                if (job.command.endsWith(" &")) {
                    job.command = job.command.substring(0, job.command.length() - 2);
                }
            }

            // Recalculate markers relative to the snapshot of jobs at entry
            char marker = ' ';
            if (index == totalJobs - 1) {
                marker = '+';
            } else if (index == totalJobs - 2) {
                marker = '-';
            }

            // If it just flipped to Done, print it now and strip it from the active list
            if (job.status.equals("Done")) {
                String statusPadded = String.format("%-24s", job.status);
                System.out.println("[" + job.id + "]" + marker + "  " + statusPadded + job.command);
                iterator.remove();
                // Adjust snapshots for subsequent entries in the same loop execution pass
                totalJobs--; 
                index--;
            }
            index++;
        }
    }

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

        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;

        while (true) {
            System.setOut(originalOut);
            System.setErr(originalErr);
            
            // POINT 1: Asynchronous automatic reaping engine evaluated right before next prompt execution
            reapCompletedJobs();
            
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

            String rawCommandString = input.trim();

            List<String> tokenList = tokenize(input);
            if (tokenList.isEmpty()) {
                continue;
            }

            // --- DETECT BACKGROUND TOKEN & ---
            boolean isBackground = false;
            if (tokenList.get(tokenList.size() - 1).equals("&")) {
                isBackground = true;
                tokenList.remove(tokenList.size() - 1); 
            }

            if (tokenList.isEmpty()) {
                continue;
            }

            // --- REDIRECTION PARSING ---
            String stdoutRedirectFile = null;
            String stderrRedirectFile = null;
            boolean isStdoutAppend = false;
            boolean isStderrAppend = false;
            int redirectIndex = -1;

            for (int i = 0; i < tokenList.size(); i++) {
                String token = tokenList.get(i);
                if (token.equals(">") || token.equals("1>")) {
                    if (i + 1 < tokenList.size()) {
                        stdoutRedirectFile = tokenList.get(i + 1);
                        isStdoutAppend = false;
                        redirectIndex = i;
                        break;
                    }
                } else if (token.equals(">>") || token.equals("1>>")) {
                    if (i + 1 < tokenList.size()) {
                        stdoutRedirectFile = tokenList.get(i + 1);
                        isStdoutAppend = true;
                        redirectIndex = i;
                        break;
                    }
                } else if (token.equals("2>")) {
                    if (i + 1 < tokenList.size()) {
                        stderrRedirectFile = tokenList.get(i + 1);
                        isStderrAppend = false;
                        redirectIndex = i;
                        break;
                    }
                } else if (token.equals("2>>")) {
                    if (i + 1 < tokenList.size()) {
                        stderrRedirectFile = tokenList.get(i + 1);
                        isStderrAppend = true;
                        redirectIndex = i;
                        break;
                    }
                }
            }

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
                System.setOut(new PrintStream(new FileOutputStream(file, isStdoutAppend)));
            }
            if (stderrRedirectFile != null && BUILTINS.contains(command)) {
                File file = new File(stderrRedirectFile);
                File parent = file.getParentFile();
                if (parent != null) parent.mkdirs();
                System.setErr(new PrintStream(new FileOutputStream(file, isStderrAppend)));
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
                        System.err.println("cd: " + parts[1] + ": No such file or directory");
                    }
                }
                closeRedirectedStreams(originalOut, originalErr);
                continue;
            }

            // --- POINT 2: jobs builtin implementation ---
            if (command.equals("jobs")) {
                // Reap any completed jobs first so they exit with "Done" status lines
                reapCompletedJobs();
                
                // Print all remaining active jobs that are still "Running"
                int totalJobs = activeJobs.size();
                for (int i = 0; i < totalJobs; i++) {
                    Job job = activeJobs.get(i);
                    char marker = ' ';
                    if (i == totalJobs - 1) {
                        marker = '+';
                    } else if (i == totalJobs - 2) {
                        marker = '-';
                    }
                    String statusPadded = String.format("%-24s", job.status);
                    System.out.println("[" + job.id + "]" + marker + "  " + statusPadded + job.command);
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
                    
                    if (stdoutRedirectFile != null) {
                        File file = new File(stdoutRedirectFile);
                        File parent = file.getParentFile();
                        if (parent != null) parent.mkdirs();
                        
                        if (isStdoutAppend) {
                            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(file));
                        } else {
                            pb.redirectOutput(file);
                        }
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }

                    if (stderrRedirectFile != null) {
                        File file = new File(stderrRedirectFile);
                        File parent = file.getParentFile();
                        if (parent != null) parent.mkdirs();
                        
                        if (isStderrAppend) {
                            pb.redirectError(ProcessBuilder.Redirect.appendTo(file));
                        } else {
                            pb.redirectError(file);
                        }
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }

                    Process process = pb.start();
                    
                    if (isBackground) {
                        jobCounter++;
                        long pid = process.pid();
                        System.out.println("[" + jobCounter + "] " + pid);
                        activeJobs.add(new Job(jobCounter, pid, rawCommandString, process));
                    } else {
                        process.waitFor();
                    }
                } catch (Exception e) {
                    System.err.println(command + ": command not found");
                }
                closeRedirectedStreams(originalOut, originalErr);
                continue;
            }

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