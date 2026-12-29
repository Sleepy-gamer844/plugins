package me.sleepyempire;

import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.File;
import java.io.IOException;
import java.util.regex.*;

public final class Main extends JavaPlugin {
    YamlConfiguration data;
    private File file;

    @Override public void onEnable() {
        saveDefaultConfig();
        file = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(file);
        Commands commands = new Commands(this);
        Menus menus = new Menus(this);
        commands.menus = menus;
        for (String name : getDescription().getCommands().keySet()) getCommand(name).setExecutor(commands);
        getServer().getPluginManager().registerEvents(new Events(this, commands), this);
        getServer().getPluginManager().registerEvents(menus, this);
        getServer().getScheduler().runTaskTimer(this, this::save, 1200L, 1200L);
        getServer().getScheduler().runTask(this, () -> new Setup(this).run());
        Bukkit.getConsoleSender().sendMessage(prefix() + color("&aEnabled! &7Type &f/se"));
    }

    @Override public void onDisable() { if (data != null) save(); }

    void save() {
        try { data.save(file); }
        catch (IOException e) { getLogger().severe("Could not save data.yml: " + e.getMessage()); }
    }

    static String color(String s) {
        Matcher m = Pattern.compile("&#([0-9a-fA-F]{6})").matcher(s);
        StringBuilder out = new StringBuilder();
        while (m.find()) m.appendReplacement(out, net.md_5.bungee.api.ChatColor.of("#" + m.group(1)).toString());
        m.appendTail(out);
        return ChatColor.translateAlternateColorCodes('&', out.toString());
    }

    /** Neon gradient, bold. */
    String glow(String text) {
        java.awt.Color a = java.awt.Color.decode(getConfig().getString("glow-from", "#00F5FF"));
        java.awt.Color b = java.awt.Color.decode(getConfig().getString("glow-to", "#FF00E6"));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            float t = text.length() < 2 ? 0 : i / (float) (text.length() - 1);
            java.awt.Color c = new java.awt.Color(
                Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
            out.append(net.md_5.bungee.api.ChatColor.of(c)).append(ChatColor.BOLD).append(text.charAt(i));
        }
        return out.toString();
    }

    String prefix() { return color("&8[") + glow(getConfig().getString("brand", "SleepyEmpire")) + color("&8] &r"); }
    void msg(org.bukkit.command.CommandSender to, String text) { to.sendMessage(prefix() + color("&7" + text)); }

    // ---- economy ----
    double balance(java.util.UUID id) { return data.getDouble("money." + id, getConfig().getDouble("economy.start")); }
    void setBalance(java.util.UUID id, double v) { data.set("money." + id, Math.round(Math.max(0, v) * 100) / 100.0); }
    void addMoney(java.util.UUID id, double v) { setBalance(id, balance(id) + v); }
    String money(double v) { return getConfig().getString("economy.symbol", "$") + String.format("%,.2f", v); }

    static void give(Player p, org.bukkit.inventory.ItemStack item) {
        p.getInventory().addItem(item).values().forEach(left -> p.getWorld().dropItemNaturally(p.getLocation(), left));
    }
}
