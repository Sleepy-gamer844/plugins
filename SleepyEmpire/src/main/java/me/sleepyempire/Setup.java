package me.sleepyempire;

import org.bukkit.Bukkit;
import java.io.File;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import com.google.gson.*;

final class Setup {
    private final Main m;
    Setup(Main main) { m = main; }

    void run() {
        if (!m.getConfig().getBoolean("setup.run-once") || !m.data.getBoolean("setup-done")) {
            m.getConfig().getStringList("setup.commands").forEach(this::console);
            m.data.set("setup-done", true);
        }
        String world = m.getConfig().getString("resource-world", "");
        if (!world.isBlank() && Bukkit.getPluginManager().isPluginEnabled("Multiverse-Core")
                && Bukkit.getWorld(world) == null && !m.data.getBoolean("resource-made")) {
            console("mv create " + world + " NORMAL");
            m.data.set("resource-made", true);
        }
        var section = m.getConfig().getConfigurationSection("downloads.plugins");
        if (!m.getConfig().getBoolean("downloads.enabled") || section == null) return;
        Map<String, String> wanted = new LinkedHashMap<>();
        for (String slug : section.getKeys(false))
            if (Bukkit.getPluginManager().getPlugin(section.getString(slug)) == null) wanted.put(slug, section.getString(slug));
        if (wanted.isEmpty()) return;
        String version = Bukkit.getMinecraftVersion();
        File folder = m.getDataFolder().getParentFile();
        Bukkit.getScheduler().runTaskAsynchronously(m, () -> wanted.forEach((slug, name) -> download(slug, name, version, folder)));
    }

    private void console(String cmd) { Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd); }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }

    /** Official Modrinth API, release builds only, checksum verified. */
    private void download(String slug, String name, String version, File folder) {
        try (HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(15)).build()) {
            String url = "https://api.modrinth.com/v2/project/" + enc(slug) + "/version?loaders=" + enc("[\"paper\"]") + "&game_versions=" + enc("[\"" + version + "\"]");
            var res = http.send(request(url), HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) throw new IllegalStateException("HTTP " + res.statusCode());
            for (JsonElement el : JsonParser.parseString(res.body()).getAsJsonArray()) {
                JsonObject v = el.getAsJsonObject();
                if (!v.get("version_type").getAsString().equals("release")) continue;
                JsonArray files = v.getAsJsonArray("files");
                JsonObject file = files.get(0).getAsJsonObject();
                for (JsonElement f : files) if (f.getAsJsonObject().get("primary").getAsBoolean()) file = f.getAsJsonObject();
                Path out = folder.toPath().resolve(Path.of(file.get("filename").getAsString()).getFileName());
                if (Files.exists(out)) return;
                var jar = http.send(request(file.get("url").getAsString()), HttpResponse.BodyHandlers.ofByteArray());
                String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-512").digest(jar.body()));
                if (jar.statusCode() != 200 || !hash.equals(file.getAsJsonObject("hashes").get("sha512").getAsString()))
                    throw new IllegalStateException("checksum mismatch");
                Files.write(out, jar.body());
                m.getLogger().warning("Downloaded " + name + ". RESTART the server to load it.");
                return;
            }
            m.getLogger().warning("No release of " + name + " for " + version + " yet, skipped.");
        } catch (Exception e) {
            m.getLogger().warning("Could not download " + name + ": " + e.getMessage());
        }
    }

    private HttpRequest request(String url) {
        return HttpRequest.newBuilder(URI.create(url)).header("User-Agent", "SleepyEmpire-plugin/1.0").timeout(Duration.ofSeconds(60)).build();
    }
}
