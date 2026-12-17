package com.leonemc.timeshop;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.logging.Level;

import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/** Downloads a newer TimeShop jar from a configured direct URL and installs it. */
public final class UpdateManager {

    private static final long MAX_DOWNLOAD_BYTES = 20L * 1024L * 1024L;
    private static final int MAX_PLUGIN_YML_BYTES = 1_000_000;

    static final class UpdateResult {
        final String messageKey;
        final Map<String, String> placeholders;
        final Path backupPath;

        UpdateResult(String messageKey, Map<String, String> placeholders, Path backupPath) {
            this.messageKey = messageKey;
            this.placeholders = placeholders;
            this.backupPath = backupPath;
        }

        static UpdateResult of(String messageKey, String... pairs) {
            Map<String, String> placeholders = new LinkedHashMap<>();
            for (int i = 0; i + 1 < pairs.length; i += 2) {
                placeholders.put(pairs[i], pairs[i + 1]);
            }
            return new UpdateResult(messageKey, placeholders, null);
        }

        void send(TimeShopPlugin plugin, CommandSender sender) {
            Object[] values = new Object[placeholders.size() * 2];
            int index = 0;
            for (Map.Entry<String, String> entry : placeholders.entrySet()) {
                values[index++] = entry.getKey();
                values[index++] = entry.getValue();
            }
            sender.sendMessage(plugin.message(messageKey, values));
        }
    }

    static final class JarInfo {
        final String name;
        final String mainClass;
        final String version;

        JarInfo(String name, String mainClass, String version) {
            this.name = name;
            this.mainClass = mainClass;
            this.version = version;
        }
    }

    private final TimeShopPlugin plugin;
    private final AtomicBoolean running = new AtomicBoolean();

    public UpdateManager(TimeShopPlugin plugin) {
        this.plugin = plugin;
    }

    public void update(CommandSender sender) {
        if (!plugin.getConfig().getBoolean("updates.enabled", false)) {
            sender.sendMessage(plugin.message("update-disabled"));
            return;
        }
        String url = plugin.getConfig().getString("updates.url", "");
        if (url == null || url.isBlank()) {
            sender.sendMessage(plugin.message("update-no-url"));
            return;
        }
        String rawChecksum = plugin.getConfig().getString("updates.sha256", "");
        String checksumUrl = plugin.getConfig().getString("updates.checksum-url", "");
        boolean allowUnverified = plugin.getConfig().getBoolean("updates.allow-unverified", false);
        boolean checksumMissing = rawChecksum == null || rawChecksum.isBlank();
        boolean checksumUrlMissing = checksumUrl == null || checksumUrl.isBlank();
        if (checksumMissing && checksumUrlMissing && !allowUnverified) {
            sender.sendMessage(plugin.message("update-checksum-required"));
            return;
        }
        String checksum = normalizeSha256(rawChecksum);
        if (!checksumMissing && checksum.isEmpty()) {
            sender.sendMessage(plugin.message("update-checksum-invalid"));
            return;
        }
        boolean allowHttp = plugin.getConfig().getBoolean("updates.allow-http", false);
        if (!running.compareAndSet(false, true)) {
            sender.sendMessage(plugin.message("update-in-progress"));
            return;
        }

        sender.sendMessage(plugin.message("update-downloading"));
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            UpdateResult result;
            try {
                result = performUpdate(url.trim(), checksum, checksumUrl == null ? "" : checksumUrl.trim(), allowHttp);
            } catch (Throwable throwable) {
                plugin.getLogger().log(Level.WARNING, "TimeShop update failed", throwable);
                result = UpdateResult.of("update-failed", "error", String.valueOf(throwable));
            }
            UpdateResult finalResult = result;
            try {
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    running.set(false);
                    finalResult.send(plugin, sender);
                });
            } catch (RuntimeException exception) {
                running.set(false);
                plugin.getLogger().warning("Could not deliver update result: " + exception.getMessage());
            }
        });
    }

    private UpdateResult performUpdate(String urlText, String expectedChecksum,
                                       String checksumUrl, boolean allowHttp) {
        String checksum = expectedChecksum;
        if (checksum.isEmpty() && !checksumUrl.isEmpty()) {
            checksum = fetchChecksum(checksumUrl, allowHttp);
            if (checksum.isEmpty()) {
                return UpdateResult.of("update-failed", "error",
                        "Could not fetch a valid SHA-256 checksum.");
            }
        }
        URI uri;
        try {
            uri = URI.create(urlText);
        } catch (IllegalArgumentException exception) {
            return UpdateResult.of("update-failed", "error", "Invalid update URL.");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !(allowHttp && scheme.equals("http"))) {
            return UpdateResult.of("update-insecure-url");
        }

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        HttpRequest request = requestBuilder(uri)
                .timeout(Duration.ofSeconds(30))
                .GET()
                .build();

        HttpResponse<InputStream> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (Exception exception) {
            return UpdateResult.of("update-failed", "error", String.valueOf(exception));
        }
        if (response.statusCode() != 200) {
            closeQuietly(response.body());
            return UpdateResult.of("update-failed", "error", "HTTP " + response.statusCode());
        }
        Optional<String> contentLength = response.headers().firstValue("Content-Length");
        if (contentLength.isPresent()) {
            try {
                if (Long.parseLong(contentLength.get()) > MAX_DOWNLOAD_BYTES) {
                    closeQuietly(response.body());
                    return UpdateResult.of("update-failed", "error", "The downloaded jar is larger than 20 MiB.");
                }
            } catch (NumberFormatException ignored) {
            }
        }

        byte[] bytes;
        try (InputStream input = response.body(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            long total = 0;
            long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
            int read;
            while ((read = input.read(buffer)) != -1) {
                if (System.nanoTime() > deadline) {
                    return UpdateResult.of("update-failed", "error", "The download timed out.");
                }
                total += read;
                if (total > MAX_DOWNLOAD_BYTES) {
                    return UpdateResult.of("update-failed", "error", "The downloaded jar is larger than 20 MiB.");
                }
                output.write(buffer, 0, read);
            }
            bytes = output.toByteArray();
        } catch (IOException exception) {
            return UpdateResult.of("update-failed", "error", "Could not read the downloaded jar.");
        }
        if (bytes.length == 0) {
            return UpdateResult.of("update-failed", "error", "The downloaded jar was empty.");
        }
        if (!checksum.isEmpty()) {
            String actual = normalizeSha256(sha256Hex(bytes));
            if (!actual.equals(checksum)) {
                return UpdateResult.of("update-failed", "error", "SHA-256 checksum did not match.");
            }
        }

        Path targetJar = currentJarPath();
        if (targetJar == null) {
            return UpdateResult.of("update-not-jar");
        }
        Path tempJar = null;
        try {
            tempJar = Files.createTempFile(targetJar.getParent(), "TimeShop-update-", ".tmp");
            Files.write(tempJar, bytes);
            return installDownloaded(tempJar, targetJar, plugin.getPluginMeta().getVersion());
        } catch (IOException | RuntimeException exception) {
            return UpdateResult.of("update-failed", "error", "Could not write the downloaded jar.");
        } finally {
            if (tempJar != null) {
                try {
                    Files.deleteIfExists(tempJar);
                } catch (IOException ignored) {
                }
            }
        }
    }

    private String fetchChecksum(String urlText, boolean allowHttp) {
        URI uri;
        try {
            uri = URI.create(urlText);
        } catch (IllegalArgumentException exception) {
            return "";
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !(allowHttp && scheme.equals("http"))) {
            return "";
        }
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        HttpRequest request = requestBuilder(uri)
                .timeout(Duration.ofSeconds(15))
                .GET()
                .build();
        try {
            HttpResponse<InputStream> response = client.send(request,
                    HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                closeQuietly(response.body());
                return "";
            }
            byte[] bytes;
            try (InputStream input = response.body()) {
                bytes = input.readNBytes(4097);
            }
            if (bytes.length == 0 || bytes.length > 4096) {
                return "";
            }
            return parseChecksumText(new String(bytes, StandardCharsets.UTF_8));
        } catch (Exception exception) {
            return "";
        }
    }

    /** Validates and installs a downloaded jar. Used by the command and self-test. */
    UpdateResult installDownloaded(Path downloadedJar, Path targetJar, String currentVersion) {
        JarInfo info = inspectJar(downloadedJar);
        if (info == null
                || !info.name.equals("TimeShop")
                || !info.mainClass.equals(TimeShopPlugin.class.getName())) {
            return UpdateResult.of("update-invalid-jar");
        }
        if (compareVersions(info.version, currentVersion) <= 0) {
            return UpdateResult.of("update-up-to-date", "version", currentVersion);
        }
        if (targetJar == null || !Files.isRegularFile(targetJar)
                || !targetJar.toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
            return UpdateResult.of("update-not-jar");
        }

        try {
            Path backupDir = plugin.getDataFolder().toPath().resolve("backups");
            Files.createDirectories(backupDir);
            String safeVersion = currentVersion.replaceAll("[^0-9A-Za-z._-]", "_");
            Path backup = backupDir.resolve("TimeShop-" + safeVersion + "-" + System.currentTimeMillis() + ".jar");
            Files.copy(targetJar, backup, StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(downloadedJar, targetJar,
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(downloadedJar, targetJar, StandardCopyOption.REPLACE_EXISTING);
            }
            return new UpdateResult("update-installed",
                    Map.of("old", currentVersion, "new", info.version, "backup", backup.toString()),
                    backup);
        } catch (IOException | RuntimeException exception) {
            return UpdateResult.of("update-failed", "error", String.valueOf(exception));
        }
    }

    static JarInfo inspectJar(Path jarPath) {
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            JarEntry pluginYaml = jar.getJarEntry("plugin.yml");
            if (pluginYaml == null || pluginYaml.isDirectory()) {
                return null;
            }
            long yamlSize = pluginYaml.getSize();
            if (yamlSize > MAX_PLUGIN_YML_BYTES) {
                return null;
            }
            byte[] yamlBytes;
            try (InputStream input = jar.getInputStream(pluginYaml)) {
                yamlBytes = input.readNBytes(MAX_PLUGIN_YML_BYTES + 1);
            }
            if (yamlBytes.length == 0 || yamlBytes.length > MAX_PLUGIN_YML_BYTES) {
                return null;
            }
            String yamlText = new String(yamlBytes, StandardCharsets.UTF_8);
            YamlConfiguration yaml = new YamlConfiguration();
            try {
                yaml.loadFromString(yamlText);
            } catch (InvalidConfigurationException exception) {
                return null;
            }
            String name = yaml.getString("name");
            String main = yaml.getString("main");
            String version = yaml.getString("version");
            String apiVersion = yaml.getString("api-version");
            if (name == null || main == null || version == null || version.isBlank()
                    || apiVersion == null || apiVersion.isBlank()) {
                return null;
            }

            JarEntry mainClass = jar.getJarEntry("com/leonemc/timeshop/TimeShopPlugin.class");
            if (mainClass == null || mainClass.isDirectory()) {
                return null;
            }
            long mainClassSize = mainClass.getSize();
            if (mainClassSize > 5_000_000L) {
                return null;
            }
            byte[] classBytes;
            try (InputStream input = jar.getInputStream(mainClass)) {
                classBytes = input.readNBytes(5_000_001);
            }
            if (classBytes.length < 10 || classBytes.length > 5_000_000) {
                return null;
            }
            int magic = ((classBytes[0] & 0xFF) << 24) | ((classBytes[1] & 0xFF) << 16)
                    | ((classBytes[2] & 0xFF) << 8) | (classBytes[3] & 0xFF);
            if (magic != 0xCAFEBABE) {
                return null;
            }
            int major = ((classBytes[6] & 0xFF) << 8) | (classBytes[7] & 0xFF);
            int runtimeMajor = Runtime.version().feature() + 44;
            if (major < 65 || major > runtimeMajor) {
                return null;
            }
            int constantPoolCount = ((classBytes[8] & 0xFF) << 8) | (classBytes[9] & 0xFF);
            if (constantPoolCount < 2) {
                return null;
            }
            long minimumClassSize = 10L + (constantPoolCount - 1L) * 3L;
            if (classBytes.length < minimumClassSize) {
                return null;
            }
            return new JarInfo(name, main, version);
        } catch (IOException | RuntimeException exception) {
            return null;
        }
    }

    static int compareVersions(String left, String right) {
        String leftText = left == null ? "" : left.trim();
        String rightText = right == null ? "" : right.trim();
        int coreCompare = compareCore(coreVersion(leftText), coreVersion(rightText));
        if (coreCompare != 0) {
            return coreCompare;
        }
        String leftPre = prerelease(leftText);
        String rightPre = prerelease(rightText);
        if (leftPre.isEmpty() && rightPre.isEmpty()) {
            return 0;
        }
        if (leftPre.isEmpty()) {
            return 1;
        }
        if (rightPre.isEmpty()) {
            return -1;
        }
        return comparePrerelease(leftPre, rightPre);
    }

    static String sha256Hex(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(data));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    static String normalizeSha256(String value) {
        if (value == null) {
            return "";
        }
        String cleaned = value.replaceAll("[\\s:_-]", "");
        return cleaned.matches("[0-9a-fA-F]{64}") ? cleaned.toLowerCase(Locale.ROOT) : "";
    }

    static String parseChecksumText(String text) {
        if (text == null) {
            return "";
        }
        for (String line : text.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String token = trimmed.split("\\s+")[0];
            String checksum = normalizeSha256(token);
            if (!checksum.isEmpty()) {
                return checksum;
            }
        }
        return "";
    }

    private static String coreVersion(String value) {
        String withoutBuild = value;
        int plus = withoutBuild.indexOf('+');
        if (plus >= 0) {
            withoutBuild = withoutBuild.substring(0, plus);
        }
        int dash = withoutBuild.indexOf('-');
        if (dash >= 0) {
            withoutBuild = withoutBuild.substring(0, dash);
        }
        return withoutBuild;
    }

    private static String prerelease(String value) {
        String withoutBuild = value;
        int plus = withoutBuild.indexOf('+');
        if (plus >= 0) {
            withoutBuild = withoutBuild.substring(0, plus);
        }
        int dash = withoutBuild.indexOf('-');
        return dash >= 0 ? withoutBuild.substring(dash + 1) : "";
    }

    private static int compareCore(String left, String right) {
        String[] a = left.isEmpty() ? new String[0] : left.split("\\.");
        String[] b = right.isEmpty() ? new String[0] : right.split("\\.");
        int length = Math.max(a.length, b.length);
        for (int i = 0; i < length; i++) {
            int leftPart = i < a.length ? leadingNumber(a[i]) : 0;
            int rightPart = i < b.length ? leadingNumber(b[i]) : 0;
            if (leftPart != rightPart) {
                return Integer.compare(leftPart, rightPart);
            }
        }
        return 0;
    }

    private static int comparePrerelease(String left, String right) {
        String[] a = left.split("\\.");
        String[] b = right.split("\\.");
        int length = Math.max(a.length, b.length);
        for (int i = 0; i < length; i++) {
            if (i >= a.length) {
                return -1;
            }
            if (i >= b.length) {
                return 1;
            }
            String leftPart = a[i];
            String rightPart = b[i];
            boolean leftNumeric = leftPart.matches("[0-9]+");
            boolean rightNumeric = rightPart.matches("[0-9]+");
            int comparison;
            if (leftNumeric && rightNumeric) {
                comparison = Integer.compare(leadingNumber(leftPart), leadingNumber(rightPart));
            } else if (leftNumeric) {
                comparison = -1;
            } else if (rightNumeric) {
                comparison = 1;
            } else {
                comparison = leftPart.compareTo(rightPart);
            }
            if (comparison != 0) {
                return comparison;
            }
        }
        return 0;
    }

    private static int leadingNumber(String part) {
        int value = 0;
        for (int i = 0; i < part.length(); i++) {
            char character = part.charAt(i);
            if (Character.isDigit(character)) {
                value = value * 10 + (character - '0');
            } else {
                break;
            }
        }
        return value;
    }

    private static void closeQuietly(InputStream input) {
        if (input == null) {
            return;
        }
        try {
            input.close();
        } catch (IOException ignored) {
        }
    }

    private static HttpRequest.Builder requestBuilder(URI uri) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .header("User-Agent", "TimeShop-Updater");
        String host = uri.getHost();
        if (host != null && host.equalsIgnoreCase("api.github.com")) {
            builder.header("Accept", "application/vnd.github.raw");
        }
        return builder;
    }

    private Path currentJarPath() {
        try {
            Path path = Path.of(TimeShopPlugin.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI());
            if (Files.isRegularFile(path)
                    && path.toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                return path;
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
