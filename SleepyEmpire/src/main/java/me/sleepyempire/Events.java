package me.sleepyempire;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.event.server.ServerListPingEvent;

final class Events implements Listener {
    private final Main m;
    private final Commands c;
    Events(Main main, Commands commands) { m = main; c = commands; }

    private String line(String key, Player p) { return Main.color(m.getConfig().getString(key, "").replace("%player%", p.getName())); }

    @EventHandler public void join(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        String brand = m.getConfig().getString("brand", "SleepyEmpire");
        e.setJoinMessage(line("join-message", p));
        p.sendTitle(m.glow(brand), Main.color("&7Welcome, &f" + p.getName()), 10, 60, 20);
        p.setPlayerListHeaderFooter(m.glow(brand), Main.color("&7/se for commands"));
        if (!p.hasPlayedBefore()) {
            if (m.data.isLocation("spawn")) p.teleportAsync(m.data.getLocation("spawn"));
            m.msg(p, "Welcome! Try &b/kit starter &7and &b/rtp");
        }
    }

    @EventHandler public void quit(PlayerQuitEvent e) {
        e.setQuitMessage(line("quit-message", e.getPlayer()));
        c.cancelWarmup(e.getPlayer());
    }

    @SuppressWarnings("deprecation")
    @EventHandler public void chat(AsyncPlayerChatEvent e) {
        String f = Main.color(m.getConfig().getString("chat-format", "%player%: %message%")).replace("%", "%%")
            .replace("%%player%%", "%1$s").replace("%%message%%", "%2$s");
        e.setFormat(f);
    }

    @EventHandler public void ping(ServerListPingEvent e) {
        e.setMotd(m.glow(m.getConfig().getString("brand", "SleepyEmpire")) + "\n" + Main.color(m.getConfig().getString("motd", "")));
    }

    @EventHandler public void move(PlayerMoveEvent e) {
        Location a = e.getFrom(), b = e.getTo();
        if (a.getBlockX() == b.getBlockX() && a.getBlockY() == b.getBlockY() && a.getBlockZ() == b.getBlockZ()) return;
        if (c.warmups.containsKey(e.getPlayer().getUniqueId())) { c.cancelWarmup(e.getPlayer()); m.msg(e.getPlayer(), "&cTeleport cancelled."); }
    }

    @EventHandler(ignoreCancelled = true) public void damage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p) {
            if (c.warmups.containsKey(p.getUniqueId())) { c.cancelWarmup(p); m.msg(p, "&cTeleport cancelled."); }
            if (atSpawn(p.getLocation())) e.setCancelled(true);
        }
    }

    @EventHandler public void death(PlayerDeathEvent e) { c.back.put(e.getEntity().getUniqueId(), e.getEntity().getLocation()); }

    private boolean atSpawn(Location l) {
        Location s = m.data.getLocation("spawn");
        int r = m.getConfig().getInt("spawn-protection-radius");
        return s != null && l.getWorld().equals(s.getWorld()) && Math.abs(l.getX() - s.getX()) <= r && Math.abs(l.getZ() - s.getZ()) <= r;
    }

    private boolean blocked(Player p, Block b) { return !p.hasPermission("empire.admin") && atSpawn(b.getLocation()); }

    @EventHandler public void breakBlock(BlockBreakEvent e) {
        if (blocked(e.getPlayer(), e.getBlock()) || m.data.contains("crates." + Menus.blockKey(e.getBlock()))) e.setCancelled(true);
    }
    @EventHandler public void place(BlockPlaceEvent e) { if (blocked(e.getPlayer(), e.getBlock())) e.setCancelled(true); }
    @EventHandler public void bucket(PlayerBucketEmptyEvent e) { if (blocked(e.getPlayer(), e.getBlock())) e.setCancelled(true); }
    @EventHandler public void explode(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> atSpawn(b.getLocation()) || m.data.contains("crates." + Menus.blockKey(b)));
    }
    @EventHandler public void blockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(b -> atSpawn(b.getLocation()) || m.data.contains("crates." + Menus.blockKey(b)));
    }
}
