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

    private static void updateJobStatuses() {
        for (Job job : activeJobs) {
            if (job.status.equals("Running") && !job.process.isAlive()) {
                job.status = "Done";
                if (job.command.endsWith(" &")) {
                    job.command = job.command.substring(0, job.command.length() - 2);
                }
            }
        }
    }

    private static void renderAndReapJobs(boolean onlyPrintDone) {
        int totalJobs = activeJobs.size();
        Iterator<Job> iterator = activeJobs.iterator();
        int index = 0;

        while (iterator.hasNext()) {
            Job job = iterator.next();

            char marker = ' ';
            if (index == totalJobs - 1) {
                marker = '+';
            } else if (index == totalJobs - 2) {
                marker = '-';
            }

            boolean isDone = job.status.equals("Done");

            if (!onlyPrintDone || isDone) {
                String statusPadded = String.format("%-24s", job.status);
                System.out.println("[" + job.id + "]" + marker + "  " + statusPadded + job.command);
            }

            if (isDone) {
                iterator.remove();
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

    // Dynamic helper to strip file redirections and locate output file targets
    private static RedirectionInfo parseRedirections(List<String> tokens) {
        RedirectionInfo info = new RedirectionInfo();
        info.cleanTokens = new ArrayList<>(tokens);

        for (int i = 0; i < info.cleanTokens.size(); i++) {
            String token = info.cleanTokens.get(i);
            if (token.equals(">") || token.equals("1>")) {
                if (i + 1 < info.cleanTokens.size()) {
                    info.stdoutRedirectFile = info.cleanTokens.get(i + 1);
                    info.isStdoutAppend = false;
                    info.cleanTokens.remove(i + 1);
                    info.cleanTokens.remove(i);
                    break;
                }
            } else if (token.equals(">>") || token.equals("1>>")) {
                if (i + 1 < info.cleanTokens.size()) {
                    info.stdoutRedirectFile = info.cleanTokens.get(i + 1);
                    info.isStdoutAppend = true;
                    info.cleanTokens.remove(i + 1);
                    info.cleanTokens.remove(i);
                    break;
                }
            } else if (token.equals("2>")) {
                if (i + 1 < info.cleanTokens.size()) {
                    info.stderrRedirectFile = info.cleanTokens.get(i + 1);
                    info.isStderrAppend = false;
                    info.cleanTokens.remove(i + 1);
                    info.cleanTokens.remove(i);
                    break;
                }
            } else if (token.equals("2>>")) {
                if (i + 1 < info.cleanTokens.size()) {
                    info.stderrRedirectFile = info.cleanTokens.get(i + 1);
                    info.isStderrAppend = true;
                    info.cleanTokens.remove(i + 1);
                    info.cleanTokens.remove(i);
                    break;
                }
            }
        }
        return info;
    }

    private static class RedirectionInfo {
        List<String> cleanTokens;
        String stdoutRedirectFile = null;
        String stderrRedirectFile = null;
        boolean isStdoutAppend = false;
        boolean isStderrAppend = false;
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        String currentDir = System.getProperty("user.dir");

        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;

        while (true) {
            System.setOut(originalOut);
            System.setErr(originalErr);
            
            updateJobStatuses();
            renderAndReapJobs(true); 
            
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

            boolean isBackground = false;
            if (tokenList.get(tokenList.size() - 1).equals("&")) {
                isBackground = true;
                tokenList.remove(tokenList.size() - 1); 
            }

            if (tokenList.isEmpty()) {
                continue;
            }

            // --- DETECT PIPELINE SIGNATURES (|) ---
            int pipeIndex = tokenList.indexOf("|");
            if (pipeIndex != -1) {
                List<String> firstCmdTokens = tokenList.subList(0, pipeIndex);
                List<String> secondCmdTokens = tokenList.subList(pipeIndex + 1, tokenList.size());

                RedirectionInfo firstRedir = parseRedirections(firstCmdTokens);
                RedirectionInfo secondRedir = parseRedirections(secondCmdTokens);

                if (firstRedir.cleanTokens.isEmpty() || secondRedir.cleanTokens.isEmpty()) {
                    System.err.println("Invalid pipeline syntax");
                    continue;
                }

                try {
                    ProcessBuilder pb1 = new ProcessBuilder(firstRedir.cleanTokens);
                    pb1.directory(new File(currentDir));
                    
                    ProcessBuilder pb2 = new ProcessBuilder(secondRedir.cleanTokens);
                    pb2.directory(new File(currentDir));

                    // Pipeline Step 1 Redirects (Inputs/Outputs)
                    if (firstRedir.stdoutRedirectFile != null) {
                        File file = new File(firstRedir.stdoutRedirectFile);
                        if (file.getParentFile() != null) file.getParentFile().mkdirs();
                        pb1.redirectOutput(firstRedir.isStdoutAppend ? ProcessBuilder.Redirect.appendTo(file) : ProcessBuilder.Redirect.to(file));
                    }
                    if (firstRedir.stderrRedirectFile != null) {
                        File file = new File(firstRedir.stderrRedirectFile);
                        if (file.getParentFile() != null) file.getParentFile().mkdirs();
                        pb1.redirectError(firstRedir.isStderrAppend ? ProcessBuilder.Redirect.appendTo(file) : ProcessBuilder.Redirect.to(file));
                    } else {
                        pb1.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }

                    // Pipeline Step 2 Redirects
                    if (secondRedir.stdoutRedirectFile != null) {
                        File file = new File(secondRedir.stdoutRedirectFile);
                        if (file.getParentFile() != null) file.getParentFile().mkdirs();
                        pb2.redirectOutput(secondRedir.isStdoutAppend ? ProcessBuilder.Redirect.appendTo(file) : ProcessBuilder.Redirect.to(file));
                    } else {
                        pb2.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }
                    if (secondRedir.stderrRedirectFile != null) {
                        File file = new File(secondRedir.stderrRedirectFile);
                        if (file.getParentFile() != null) file.getParentFile().mkdirs();
                        pb2.redirectError(secondRedir.isStderrAppend ? ProcessBuilder.Redirect.appendTo(file) : ProcessBuilder.Redirect.to(file));
                    } else {
                        pb2.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }

                    // Start the interconnected OS chain
                    List<Process> pipeline = ProcessBuilder.startPipeline(Arrays.asList(pb1, pb2));
                    Process finalProcess = pipeline.get(pipeline.size() - 1);

                    if (isBackground) {
                        int nextJobId = 1;
                        if (!activeJobs.isEmpty()) {
                            int highestId = 0;
                            for (Job job : activeJobs) {
                                if (job.id > highestId) highestId = job.id;
                            }
                            nextJobId = highestId + 1;
                        }
                        System.out.println("[" + nextJobId + "] " + finalProcess.pid());
                        activeJobs.add(new Job(nextJobId, finalProcess.pid(), rawCommandString, finalProcess));
                    } else {
                        // In the foreground, we must block wait sequentially for all chain elements
                        for (Process p : pipeline) {
                            p.waitFor();
                        }
                    }
                } catch (Exception e) {
                    System.err.println("Pipeline execution error: " + e.getMessage());
                }
                continue;
            }

            // --- STANDARD NON-PIPELINE COMMAND PATHWAY ---
            RedirectionInfo redir = parseRedirections(tokenList);
            String[] parts = redir.cleanTokens.toArray(new String[0]);
            String command = parts[0];

            // Setup redirection streams for Builtins
            if (redir.stdoutRedirectFile != null && BUILTINS.contains(command)) {
                File file = new File(redir.stdoutRedirectFile);
                if (file.getParentFile() != null) file.getParentFile().mkdirs();
                System.setOut(new PrintStream(new FileOutputStream(file, redir.isStdoutAppend)));
            }
            if (redir.stderrRedirectFile != null && BUILTINS.contains(command)) {
                File file = new File(redir.stderrRedirectFile);
                if (file.getParentFile() != null) file.getParentFile().mkdirs();
                System.setErr(new PrintStream(new FileOutputStream(file, redir.isStderrAppend)));
            }

            // Builtin Routes
            if (command.equals("exit")) {
                int exitCode = 0;
                if (parts.length > 1) {
                    try { exitCode = Integer.parseInt(parts[1]); } catch (NumberFormatException e) { exitCode = 0; }
                }
                scanner.close();
                System.exit(exitCode);
            }

            if (command.equals("echo")) {
                StringBuilder sb = new StringBuilder();
                for (int i = 1; i < parts.length; i++) {
                    if (i > 1) sb.append(" ");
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
                        System.out.println(fullPath != null ? target + " is " + fullPath : target + ": not found");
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
                        if (home != null) target = home + target.substring(1);
                    }

                    File dir = target.startsWith("/") ? new File(target) : new File(currentDir, target);
                    if (dir.isDirectory()) {
                        currentDir = dir.getCanonicalPath();
                    } else {
                        System.err.println("cd: " + parts[1] + ": No such file or directory");
                    }
                }
                closeRedirectedStreams(originalOut, originalErr);
                continue;
            }

            if (command.equals("jobs")) {
                updateJobStatuses();
                renderAndReapJobs(false); 
                closeRedirectedStreams(originalOut, originalErr);
                continue;
            }

            // External Path Command Execution
            String fullPath = findExecutable(command);
            if (fullPath != null) {
                try {
                    ProcessBuilder pb = new ProcessBuilder(parts);
                    pb.directory(new File(currentDir));
                    
                    if (redir.stdoutRedirectFile != null) {
                        File file = new File(redir.stdoutRedirectFile);
                        pb.redirectOutput(redir.isStdoutAppend ? ProcessBuilder.Redirect.appendTo(file) : ProcessBuilder.Redirect.to(file));
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }

                    if (redir.stderrRedirectFile != null) {
                        File file = new File(redir.stderrRedirectFile);
                        pb.redirectError(redir.isStderrAppend ? ProcessBuilder.Redirect.appendTo(file) : ProcessBuilder.Redirect.to(file));
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }

                    Process process = pb.start();
                    
                    if (isBackground) {
                        int nextJobId = 1;
                        if (!activeJobs.isEmpty()) {
                            int highestId = 0;
                            for (Job job : activeJobs) {
                                if (job.id > highestId) highestId = job.id;
                            }
                            nextJobId = highestId + 1;
                        }
                        System.out.println("[" + nextJobId + "] " + process.pid());
                        activeJobs.add(new Job(nextJobId, process.pid(), rawCommandString, process));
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