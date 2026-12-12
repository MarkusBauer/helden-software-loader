package de.mb.heldensoftware.customentries.update;

import autoUpdater.HeldenStarterPatched;
import autoUpdater.gui.UpdaterFrame;
import autoUpdater.DownloaderPatched;
import autoUpdater.helper.OnlineStatus;
import autoUpdater.helper.Util;

import helden.framework.Einstellungen;

import javax.swing.*;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.io.UnsupportedEncodingException;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;

public class StandalonePluginUpdater {

    protected String name;
    protected String updateUrl;
    protected String channelPw;
    protected File pluginJar;
    protected String mainJar;

    public StandalonePluginUpdater(String name, String updateUrl) {
        this(name, updateUrl, "", null);
    }

    public StandalonePluginUpdater(String name, String updateUrl, String channelPw, File pluginJar) {
        this.name = name;
        this.updateUrl = updateUrl;
        this.channelPw = channelPw;
        this.pluginJar = pluginJar == null ? getDefaultJarFile() : pluginJar;
        this.mainJar = System.getProperty("java.class.path");
    }

    public File getDefaultJarFile() {
        try {
            return new File(getClass().getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (URISyntaxException e) {
            throw new RuntimeException(e);
        }
    }

    public String getChannelPw() {
        return channelPw;
    }

    public void setChannelPw(String channelPw) {
        this.channelPw = channelPw;
    }

    public static StandalonePluginUpdater createFromArgs(String[] args) {
        StandalonePluginUpdater updater = new StandalonePluginUpdater(null, "", "", null);
        for (String arg : args) {
            try {
                if (arg.startsWith("-jPluginJar=")) {
                    updater.pluginJar = new File(URLDecoder.decode(arg.substring("-jPluginJar=".length()), "UTF-8"));
                } else if (arg.startsWith("-jMainJar=")) {
                    updater.mainJar = URLDecoder.decode(arg.substring("-jMainJar=".length()), "UTF-8");
                } else if (arg.startsWith("-jChannelPw=")) {
                    updater.channelPw = URLDecoder.decode(arg.substring("-jChannelPw=".length()), "UTF-8");
                } else if (arg.startsWith("-jUpdateUrl=")) {
                    updater.updateUrl = URLDecoder.decode(arg.substring("-jUpdateUrl=".length()), "UTF-8");
                } else if (arg.startsWith("-jName=")) {
                    updater.name = URLDecoder.decode(arg.substring("-jName=".length()), "UTF-8");
                }
            } catch (UnsupportedEncodingException e) {
                throw new RuntimeException(e);
            }
        }
        return updater;
    }

    public static void main(String[] args) {
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
        StandalonePluginUpdater updater = StandalonePluginUpdater.createFromArgs(args);
        updater.update();
        if (updater.mainJar != null)
            new HeldenStarterPatched().startHelden(new File(updater.mainJar));
    }

    public OnlineStatus checkForUpdates() {
        try {
            OnlineStatus oStatus = new OnlineStatus(updateUrl, channelPw, Util.getMd5(pluginJar));
            if (pluginJar.exists() && !Util.getMd5(pluginJar).equals(oStatus.getMd5Hash())) {
                return oStatus;
            }
        } catch (IOException | NullPointerException e) {
            e.printStackTrace();
        }
        return null;
    }

    public boolean update() {
        boolean result = false;
        UpdaterFrame frame = new UpdaterFrame(name);
        frame.setVisible(true);

        try {
            frame.setStatusText("Lade Onlinestatus");
            OnlineStatus oStatus = new OnlineStatus(updateUrl, channelPw, Util.getMd5(pluginJar));
            if (pluginJar.exists()) {
                if (Util.getMd5(pluginJar).equals(oStatus.getMd5Hash())) {
                    frame.dispose();
                    JOptionPane.showMessageDialog(frame, "Kein Update notwendig!");
                } else {
                    DownloaderPatched downloader = new DownloaderPatched(oStatus, pluginJar, frame);
                    Thread t = new Thread(downloader);
                    t.start();
                    t.join();
                    frame.dispose();
                    result = downloader.isSuccessful();
                }
            } else {
                JOptionPane.showMessageDialog(frame, "Jar nicht gefunden!");
            }
        } catch (Exception var6) {
            var6.printStackTrace();
            JOptionPane.showMessageDialog(frame, "Server nicht erreichbar!");
        }

        frame.dispose();
        return result;
    }

    public void updateInNewProcess() {
        try {
            File jarDir = pluginJar.getAbsoluteFile().getParentFile();
            boolean jarDirWritable = isWritableDirectory(jarDir);
            if (!jarDirWritable && !isWindowsWithUAC()) {
                JOptionPane.showMessageDialog(null,
                        "Keine Schreibrechte für " + jarDir + ".\nBitte das Update manuell herunterladen und installieren.",
                        "Updater", JOptionPane.WARNING_MESSAGE);
                return;
            }
            // Without write access (Windows: e.g. installed in "Program Files"), the updater runs with admin rights,
            // but this (unprivileged) process still has to put the temporary jar somewhere writable.
            File workDir = jarDirWritable ? jarDir : getHeldenPluginDir();

            File thisJar = getDefaultJarFile();
            File tempJar = getTempJar(workDir);
            Files.copy(thisJar.toPath(), tempJar.toPath(), StandardCopyOption.REPLACE_EXISTING);

            ArrayList<String> cmd = new ArrayList<>();
            cmd.add(JvmFinder.getJvmExecutable());
            cmd.add("-cp");
            cmd.add(tempJar.getAbsolutePath());
            cmd.add(getClass().getName());
            cmd.add("-jPluginJar=" + URLEncoder.encode(pluginJar.getAbsolutePath(), "UTF-8"));
            cmd.add("-jChannelPw=" + URLEncoder.encode(channelPw, "UTF-8"));
            cmd.add("-jUpdateUrl=" + URLEncoder.encode(updateUrl, "UTF-8"));
            cmd.add("-jName=" + URLEncoder.encode(name, "UTF-8"));
            if (mainJar.endsWith(".jar"))
                cmd.add("-jMainJar=" + URLEncoder.encode(new File(mainJar).getAbsolutePath(), "UTF-8"));

            System.out.println("[PluginUpdater] Command (" + (jarDirWritable ? "normal" : "elevated") + "): ");
            for (String s : cmd)
                System.out.print("\"" + s + "\" ");
            System.out.println("");

            if (jarDirWritable) {
                Runtime.getRuntime().exec(cmd.toArray(new String[0]), null, workDir);
            } else if (!startElevated(cmd, workDir)) {
                // UAC prompt declined or PowerShell failed => keep Helden running
                JOptionPane.showMessageDialog(null,
                        "Der Updater konnte nicht mit Administratorrechten gestartet werden.\n" +
                                "Bitte das Update manuell herunterladen und installieren.",
                        "Updater", JOptionPane.WARNING_MESSAGE);
                return;
            }
            System.exit(0);
        } catch (IOException | InterruptedException | RuntimeException e) {
            e.printStackTrace();
            JOptionPane.showMessageDialog(null, "Updater konnte nicht gestartet werden:\n" + e,
                    "Updater", JOptionPane.ERROR_MESSAGE);
        }
    }

    /**
     * Windows Vista and newer: writing to protected folders (like "Program Files") requires admin rights (UAC).
     */
    protected static boolean isWindowsWithUAC() {
        String os = System.getProperty("os.name");
        return os.startsWith("Windows") && !os.equals("Windows XP");
    }

    /**
     * Checks by actually creating a file: on Windows, the file attributes do not reflect ACLs / UAC.
     */
    protected static boolean isWritableDirectory(File dir) {
        try {
            File test = File.createTempFile("schreibtest", ".tmp", dir);
            if (!test.delete())
                test.deleteOnExit();
            return true;
        } catch (IOException | SecurityException e) {
            return false;
        }
    }

    protected static File getHeldenPluginDir() {
        return new File(Einstellungen.getInstance().getPfade().getPfad("pluginPfad"));
    }

    /**
     * Starts cmd with admin rights (UAC prompt) using PowerShell's "Start-Process -Verb RunAs".
     * The script is passed Base64-encoded, so only the quoting inside the script matters.
     *
     * @return true if the elevated process has been started, false if the user declined or PowerShell failed.
     */
    protected static boolean startElevated(List<String> cmd, File workDir) throws IOException, InterruptedException {
        StringBuilder args = new StringBuilder();
        for (String arg : cmd.subList(1, cmd.size())) {
            if (args.length() > 0)
                args.append(' ');
            args.append(quoteWindowsArgument(arg));
        }
        String script = "try {\n" +
                "  Start-Process -FilePath " + quotePowerShell(cmd.get(0)) +
                " -ArgumentList " + quotePowerShell(args.toString()) +
                " -WorkingDirectory " + quotePowerShell(workDir.getAbsolutePath()) +
                " -Verb RunAs -ErrorAction Stop\n" +
                "} catch {\n" +
                "  [Console]::Error.WriteLine($_.Exception.Message)\n" +
                "  exit 1\n" +
                "}\n";
        String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));

        ProcessBuilder pb = new ProcessBuilder(getPowerShellExecutable(), "-NoProfile", "-NonInteractive",
                "-WindowStyle", "Hidden", "-EncodedCommand", encoded);
        pb.directory(workDir);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        p.getOutputStream().close();
        String output = readFully(p.getInputStream());
        int exitCode = p.waitFor();
        if (exitCode != 0) {
            System.err.println("[PluginUpdater] Elevation failed (exit code " + exitCode + "): " + output);
            return false;
        }
        return true;
    }

    protected static String getPowerShellExecutable() {
        String systemRoot = System.getenv("SystemRoot");
        if (systemRoot != null) {
            File ps = new File(systemRoot, "System32\\WindowsPowerShell\\v1.0\\powershell.exe");
            if (ps.isFile())
                return ps.getAbsolutePath();
        }
        return "powershell.exe";
    }

    /**
     * Quotes an argument for a Windows command line (parsed by CommandLineToArgvW / the MS C runtime).
     */
    protected static String quoteWindowsArgument(String arg) {
        if (!arg.isEmpty() && arg.indexOf(' ') < 0 && arg.indexOf('\t') < 0 && arg.indexOf('"') < 0)
            return arg;
        StringBuilder sb = new StringBuilder("\"");
        int backslashes = 0;
        for (char c : arg.toCharArray()) {
            if (c == '\\') {
                backslashes++;
                continue;
            }
            // backslashes are only special in front of a quote
            appendBackslashes(sb, c == '"' ? backslashes * 2 + 1 : backslashes);
            backslashes = 0;
            sb.append(c);
        }
        appendBackslashes(sb, backslashes * 2); // in front of the closing quote
        return sb.append('"').toString();
    }

    private static void appendBackslashes(StringBuilder sb, int count) {
        for (int i = 0; i < count; i++)
            sb.append('\\');
    }

    /**
     * Single-quoted PowerShell string literal. PowerShell also treats typographic single quotes as quotes.
     */
    protected static String quotePowerShell(String s) {
        StringBuilder sb = new StringBuilder("'");
        for (char c : s.toCharArray()) {
            if (c == '\'' || c == '\u2018' || c == '\u2019' || c == '\u201A' || c == '\u201B')
                sb.append(c);
            sb.append(c);
        }
        return sb.append('\'').toString();
    }

    private static String readFully(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int n;
        while ((n = in.read(buffer)) != -1)
            out.write(buffer, 0, n);
        return out.toString();
    }

    protected File getTempJar(File dir) {
        return new File(dir, getDefaultJarFile().getName() + ".tmp");
    }

    public void removeTempJar() {
        getTempJar(pluginJar.getAbsoluteFile().getParentFile()).delete();
        try {
            getTempJar(getHeldenPluginDir()).delete();
        } catch (RuntimeException e) {
            e.printStackTrace();
        }
    }
}
