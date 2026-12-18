// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.game;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jackhuang.hmcl.ui.Controllers;
import org.jackhuang.hmcl.ui.FXUtils;
import org.jackhuang.hmcl.ui.construct.MessageDialogPane;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jackhuang.hmcl.util.versioning.VersionNumber;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;

/// Detects generic FML/NeoForge mod dependency and version mismatches from game output.
@NotNullByDefault
public final class ModMismatchDetector {
    /// Matches "Mod <id> requires <dependency> <version>".
    private static final Pattern REQUIRES = Pattern.compile(
            "Mod (\\S+) requires ([\\w-]+) ([\\w.+-]+)");

    /// Matches "Currently, <dependency> is <version>".
    private static final Pattern CURRENT = Pattern.compile(
            "Currently, ([\\w-]+) is ([\\w.+-]+)");

    /// Matches the crash-report form "Mod ID: 'x', Requested by: 'y', Expected range: ..., Actual version: 'z'".
    private static final Pattern CRASH_REPORT = Pattern.compile(
            "Mod ID: '([^']+)', Requested by: '([^']+)', Expected range: (?:\\[)?'?([^'\\],]+)'?.*?Actual version: '([^']+)'",
            Pattern.DOTALL);

    /// Matches Fabric Loader 0.15+ "NEG_HARD_DEP sodium ... {breaks iris @ [<=1.11.4]}".
    private static final Pattern FABRIC_BREAKS = Pattern.compile(
            "NEG_HARD_DEP\\s+(?<mod>\\S+)\\s+\\S+\\s+\\{breaks\\s+(?<dependency>[\\w-]+)\\s+@\\s+\\[(?<range>[^\\]]+)]");

    private ModMismatchDetector() {
    }

    /// Returns a mismatch description when both lines are present, otherwise null.
    public static @Nullable Mismatch detect(String text) {
        Matcher fabricBreak = FABRIC_BREAKS.matcher(text);
        if (fabricBreak.find()) {
            String mod = fabricBreak.group("mod");
            String dependency = fabricBreak.group("dependency");
            String range = fabricBreak.group("range").trim();
            String current = fabricDependencyVersion(text, dependency);
            return new Mismatch(mod, dependency, range, current, true);
        }

        Matcher report = CRASH_REPORT.matcher(text);
        if (report.find()) {
            String expected = report.group(3).replaceAll("^[\\[']+", "").replaceAll("[\\]']+$", "");
            return new Mismatch(report.group(2), report.group(1), expected, report.group(4));
        }

        Matcher requires = REQUIRES.matcher(text);
        if (!requires.find()) {
            return null;
        }
        Matcher current = CURRENT.matcher(text);
        if (!current.find()) {
            return null;
        }
        return new Mismatch(requires.group(1), requires.group(2), requires.group(3), current.group(2));
    }

    /// Finds the installed version named in Fabric's root-mod or fix line.
    private static String fabricDependencyVersion(String text, String dependency) {
        Matcher root = Pattern.compile("ROOT_FORCELOAD_SINGLE\\s+" + Pattern.quote(dependency) + "\\s+(\\S+)")
                .matcher(text);
        if (root.find()) {
            String version = root.group(1);
            return version.endsWith("]") ? version.substring(0, version.length() - 1) : version;
        }
        Matcher fix = Pattern.compile("remove\\s+\\[\\s*" + Pattern.quote(dependency) + "\\s+(\\S+)")
                .matcher(text);
        if (fix.find()) {
            String version = fix.group(1);
            return version.endsWith("]") ? version.substring(0, version.length() - 1) : version;
        }
        return "";
    }

    /// Shows the mismatch dialog.
    public static void show(HMCLGameInstance instance, Mismatch mismatch) {
        MessageDialogPane.Builder builder = new MessageDialogPane.Builder(
                i18n("game.mod_mismatch.message", mismatch.mod(), mismatch.dependency(),
                        mismatch.required(), mismatch.current()),
                i18n("game.mod_mismatch.title"),
                MessageDialogPane.MessageType.ERROR)
                .addAction(i18n("game.mod_mismatch.open_mods"),
                        () -> FXUtils.openFolder(instance.getRunDirectory().resolve("mods")))
                .addCancel(i18n("button.close"), null);
        Controllers.dialog(builder.build());
    }

    /// Reads recent logs and crash reports from the instance and detects a mismatch.
    public static @Nullable Mismatch detectFromInstance(HMCLGameInstance instance) {
        StringBuilder text = new StringBuilder();
        try {
            Path latest = instance.getRunDirectory().resolve("logs/latest.log");
            if (Files.isReadable(latest)) {
                text.append(Files.readString(latest));
            }
        } catch (Exception ignored) {
        }
        try {
            Path dir = instance.getRunDirectory().resolve("crash-reports");
            if (Files.isDirectory(dir)) {
                try (var stream = Files.list(dir)) {
                    for (Path report : stream.filter(path -> path.getFileName().toString().endsWith(".txt"))
                            .sorted(java.util.Comparator.comparing((Path path) -> {
                                try {
                                    return Files.getLastModifiedTime(path).toMillis();
                                } catch (Exception e) {
                                    return 0L;
                                }
                            }).reversed()).limit(2).toList()) {
                        text.append(Files.readString(report));
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return detect(text.toString());
    }

    /// Installs a known fix, or opens Modrinth for the mod that should be updated.
    public static void installFix(HMCLGameInstance instance, Mismatch mismatch) {
        if (mismatch.conflicts()) {
            installCompatibleDependency(instance, mismatch);
            return;
        }
        if (mismatch.fixTarget().toLowerCase(Locale.ROOT).contains("neoloadingvulkanfix")) {
            org.jackhuang.hmcl.ui.VulkanErrorDialog.installLatest(instance);
        } else {
            FXUtils.openLink("https://modrinth.com/mods?q="
                    + URLEncoder.encode(mismatch.fixTarget(), StandardCharsets.UTF_8));
        }
    }

    /// Resolves a newer compatible version from Modrinth and replaces the
    /// conflicting jar; when no compatible version exists, gives a clear error.
    private static void installCompatibleDependency(HMCLGameInstance instance, Mismatch mismatch) {
        String dependency = mismatch.dependency();
        String mcVersion = gameVersion(instance);
        String loader = detectLoader(instance, dependency);
        String currentVersion = numericPart(mismatch.current());

        JsonArray versions;
        try {
            versions = JsonParser.parseString(fetch("https://api.modrinth.com/v2/project/"
                    + URLEncoder.encode(dependency, StandardCharsets.UTF_8) + "/version"))
                    .getAsJsonArray();
        } catch (Exception e) {
            throw new IllegalStateException(i18n("game.mod_mismatch.lookup_failed", dependency), e);
        }

        JsonObject best = null;
        String bestVersion = "";
        for (JsonElement element : versions) {
            JsonObject version = element.getAsJsonObject();
            if (!contains(version.getAsJsonArray("game_versions"), mcVersion)) continue;
            if (loader != null && !contains(version.getAsJsonArray("loaders"), loader)) continue;
            String number = string(version, "version_number");
            String numeric = numericPart(number);
            if (!currentVersion.isEmpty() && VersionNumber.compare(numeric, currentVersion) <= 0) continue;
            if (best == null || VersionNumber.compare(numeric, bestVersion) > 0) {
                best = version;
                bestVersion = numeric;
            }
        }

        if (best == null) {
            throw new IllegalStateException(i18n("game.mod_mismatch.no_compatible",
                    mcVersion, dependency, mismatch.current()));
        }

        JsonArray files = best.getAsJsonArray("files");
        JsonObject selected = null;
        if (files != null) {
            for (JsonElement element : files) {
                JsonObject file = element.getAsJsonObject();
                if (selected == null || Boolean.TRUE.equals(file.get("primary").getAsBoolean())) {
                    selected = file;
                    if (Boolean.TRUE.equals(file.get("primary").getAsBoolean())) break;
                }
            }
        }
        if (selected == null) {
            throw new IllegalStateException(i18n("game.mod_mismatch.lookup_failed", dependency));
        }

        String url = string(selected, "url");
        String filename = string(selected, "filename");
        Path mods = instance.getRunDirectory().resolve("mods");
        Path temp = null;
        try {
            Files.createDirectories(mods);
            temp = Files.createTempFile(mods, ".silentcraft-", ".download");
            try (InputStream in = new URL(url).openStream()) {
                Files.copy(in, temp, StandardCopyOption.REPLACE_EXISTING);
            }
            try (var stream = Files.list(mods)) {
                for (Path old : stream.filter(path -> path.getFileName().toString()
                        .toLowerCase(Locale.ROOT).contains(dependency.toLowerCase(Locale.ROOT))).toList()) {
                    if (!old.getFileName().toString().equals(filename)) Files.deleteIfExists(old);
                }
            }
            Files.move(temp, mods.resolve(filename), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            if (temp != null) {
                try { Files.deleteIfExists(temp); } catch (Exception ignored) {}
            }
            throw new IllegalStateException(i18n("game.mod_mismatch.download_failed", dependency), e);
        }
    }

    /// Reads the Minecraft version from the instance patches.
    private static String gameVersion(HMCLGameInstance instance) {
        var patches = instance.getManifest().patches();
        if (patches != null) {
            for (var patch : patches) {
                if ("game".equals(patch.id()) && patch.version() != null) return patch.version();
            }
        }
        var inherits = instance.getManifest().inheritsFrom();
        return inherits != null ? inherits.toString() : instance.getId().toString();
    }

    /// Guesses the loader from the installed dependency filename, then patches.
    private static String detectLoader(HMCLGameInstance instance, String dependency) {
        try {
            Path mods = instance.getRunDirectory().resolve("mods");
            if (Files.isDirectory(mods)) {
                try (var stream = Files.list(mods)) {
                    for (Path path : stream.toList()) {
                        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
                        if (!name.contains(dependency.toLowerCase(Locale.ROOT))) continue;
                        if (name.contains("neoforge")) return "neoforge";
                        if (name.contains("fabric")) return "fabric";
                        if (name.contains("quilt")) return "quilt";
                        if (name.contains("forge")) return "forge";
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static boolean contains(JsonArray array, String value) {
        if (array == null) return false;
        for (JsonElement element : array) {
            if (value.equals(element.getAsString())) return true;
        }
        return false;
    }

    private static String string(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element == null || element.isJsonNull() ? "" : element.getAsString();
    }

    private static String numericPart(String version) {
        Matcher matcher = Pattern.compile("^(\\d+(?:\\.\\d+)*)").matcher(version);
        return matcher.find() ? matcher.group(1) : version;
    }

    private static String fetch(String url) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(12000);
        connection.setRequestProperty("User-Agent", "SilentCraft-Launcher");
        try (InputStream in = connection.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } finally {
            connection.disconnect();
        }
    }

    /// One detected mod dependency mismatch.
    public record Mismatch(String mod, String dependency, String required, String current,
                           boolean conflicts) {
        public Mismatch(String mod, String dependency, String required, String current) {
            this(mod, dependency, required, current, false);
        }

        /// The mod whose jar should be updated or removed to resolve the problem.
        public String fixTarget() {
            return conflicts ? dependency : mod;
        }
    }
}
