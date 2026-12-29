package me.sleepyempire;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

final class Commands implements CommandExecutor {
    private final Main m;
    Menus menus;
    private record Request(UUID from, boolean here, long expires) {}
    private final Map<UUID, Request> requests = new HashMap<>();
    private final Map<UUID, UUID> replies = new HashMap<>();
    private final Map<UUID, Long> rtpCooldown = new HashMap<>();
    final Map<UUID, Location> back = new HashMap<>();
    final Map<UUID, Integer> warmups = new HashMap<>();
    final Set<UUID> afk = new HashSet<>();

    Commands(Main main) { m = main; }

    void teleport(Player p, Location to) {
        if (to == null || to.getWorld() == null) { m.msg(p, "&cThat location is unavailable."); return; }
        cancelWarmup(p);
        int secs = p.hasPermission("empire.admin") ? 0 : m.getConfig().getInt("teleport.warmup-seconds");
        if (secs > 0) m.msg(p, "Teleporting in &b" + secs + "s&7, don't move!");
        warmups.put(p.getUniqueId(), Bukkit.getScheduler().runTaskLater(m, () -> {
            warmups.remove(p.getUniqueId());
            if (!p.isOnline()) return;
            back.put(p.getUniqueId(), p.getLocation());
            p.teleportAsync(to);
            m.msg(p, "&aTeleported!");
        }, secs * 20L).getTaskId());
    }

    void cancelWarmup(Player p) {
        Integer id = warmups.remove(p.getUniqueId());
        if (id != null) Bukkit.getScheduler().cancelTask(id);
    }

    /** Positive finite number or -1 (blocks NaN/Infinity money exploits). */
    static double amount(String s) {
        try {
            double v = Math.round(Double.parseDouble(s) * 100) / 100.0;
            return Double.isFinite(v) && v > 0 && v <= 1e12 ? v : -1;
        } catch (NumberFormatException e) { return -1; }
    }

    @Override public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        String c = cmd.getName();
        switch (c) {
            case "help" -> {
                m.msg(s, "&bCommands");
                s.sendMessage(Main.color("&fTeleport: &7/spawn /home /sethome /delhome /homes /warp /warps /tpa /tpahere /tpaccept /tpdeny /back /rtp"));
                s.sendMessage(Main.color("&fMoney: &7/bal /pay /baltop /sell /shop /ah /daily /kit"));
                s.sendMessage(Main.color("&fOther: &7/msg /r /craft /ec /trash /hat /ping /afk /rules"));
                if (s.hasPermission("empire.admin")) s.sendMessage(Main.color("&cAdmin: &7/setspawn /setwarp /delwarp /eco /crate /fly /heal /feed /god /gm /speed /repair /invsee /day /night /sun /broadcast /clearchat /sereload"));
                return true;
            }
            case "rules" -> { m.getConfig().getStringList("rules").forEach(r -> s.sendMessage(Main.color(r))); return true; }
            case "sereload" -> { m.reloadConfig(); m.msg(s, "&aConfig reloaded."); return true; }
            case "broadcast" -> { if (a.length == 0) return false; Bukkit.broadcastMessage(m.prefix() + Main.color(String.join(" ", a))); return true; }
            case "clearchat" -> { for (int i = 0; i < 100; i++) Bukkit.broadcastMessage(" "); return true; }
            case "eco" -> {
                if (a.length < 3) { m.msg(s, "/eco <give|take|set> <player> <amount>"); return true; }
                Player t = Bukkit.getPlayerExact(a[1]); double v = amount(a[2]);
                if (t == null || v < 0) { m.msg(s, "&cPlayer offline or bad amount."); return true; }
                UUID id = t.getUniqueId();
                switch (a[0].toLowerCase()) {
                    case "give" -> m.addMoney(id, v);
                    case "take" -> m.addMoney(id, -v);
                    case "set" -> m.setBalance(id, v);
                    default -> { m.msg(s, "&cUse give, take or set."); return true; }
                }
                m.msg(s, t.getName() + " now has &a" + m.money(m.balance(id)));
                return true;
            }
            case "crate" -> {
                if (a.length >= 3 && a[0].equalsIgnoreCase("give")) {
                    Player t = Bukkit.getPlayerExact(a[1]);
                    String type = a[2].toLowerCase();
                    if (t == null || !m.getConfig().isConfigurationSection("crates." + type)) { m.msg(s, "&cBad player or crate."); return true; }
                    int n = a.length > 3 ? (int) Math.max(1, Math.min(64, amount(a[3]))) : 1;
                    Main.give(t, menus.key(type, n));
                    m.msg(t, "You got &b" + n + "x " + type + " &7key!");
                } else if (a.length == 2 && a[0].equalsIgnoreCase("set") && s instanceof Player p) {
                    var block = p.getTargetBlockExact(5);
                    if (block == null || !m.getConfig().isConfigurationSection("crates." + a[1])) { m.msg(p, "&cLook at a block and use a real crate name."); return true; }
                    m.data.set("crates." + Menus.blockKey(block), a[1]);
                    m.msg(p, "&aCrate placed.");
                } else if (a.length == 1 && a[0].equalsIgnoreCase("remove") && s instanceof Player p) {
                    var block = p.getTargetBlockExact(5);
                    if (block != null) m.data.set("crates." + Menus.blockKey(block), null);
                    m.msg(p, "Crate removed.");
                } else m.msg(s, "/crate set <type> | remove | give <player> <type> [amount]");
                return true;
            }
            default -> {}
        }
        if (!(s instanceof Player p)) { m.msg(s, "Players only."); return true; }
        UUID id = p.getUniqueId();
        String name = a.length > 0 ? a[0].toLowerCase().replaceAll("[^a-z0-9_]", "") : "home";
        Player target = a.length > 0 ? Bukkit.getPlayerExact(a[0]) : null;
        switch (c) {
            case "spawn" -> teleport(p, m.data.isLocation("spawn") ? m.data.getLocation("spawn") : p.getServer().getWorlds().get(0).getSpawnLocation());
            case "setspawn" -> { m.data.set("spawn", p.getLocation()); p.getWorld().setSpawnLocation(p.getLocation()); m.msg(p, "&aSpawn set."); }
            case "sethome" -> {
                ConfigurationSection h = m.data.getConfigurationSection("homes." + id);
                int max = m.getConfig().getInt(p.hasPermission("empire.admin") ? "homes.admin" : "homes.default");
                if (name.isEmpty()) m.msg(p, "&cUse letters or numbers.");
                else if (h != null && !h.contains(name) && h.getKeys(false).size() >= max) m.msg(p, "&cHome limit: " + max);
                else { m.data.set("homes." + id + "." + name, p.getLocation()); m.msg(p, "&aHome &f" + name + " &aset."); }
            }
            case "home" -> { Location l = m.data.getLocation("homes." + id + "." + name); if (l == null) m.msg(p, "&cNo home called " + name); else teleport(p, l); }
            case "delhome" -> { m.data.set("homes." + id + "." + name, null); m.msg(p, "Home " + name + " deleted."); }
            case "homes", "warps" -> {
                ConfigurationSection sec = m.data.getConfigurationSection(c.equals("homes") ? "homes." + id : "warps");
                m.msg(p, c + ": &f" + (sec == null ? "none" : String.join(", ", sec.getKeys(false))));
            }
            case "setwarp" -> { if (a.length == 0) return false; m.data.set("warps." + name, p.getLocation()); m.msg(p, "&aWarp set."); }
            case "delwarp" -> { if (a.length == 0) return false; m.data.set("warps." + name, null); m.msg(p, "Warp deleted."); }
            case "warp" -> { Location l = m.data.getLocation("warps." + name); if (l == null) m.msg(p, "&cNo such warp. /warps"); else teleport(p, l); }
            case "tpa", "tpahere" -> {
                if (target == null || target == p) m.msg(p, "&cPlayer not found.");
                else if (m.data.getBoolean("tpoff." + target.getUniqueId())) m.msg(p, "&cThey have TPA turned off.");
                else {
                    int secs = m.getConfig().getInt("teleport.tpa-expire-seconds");
                    requests.put(target.getUniqueId(), new Request(id, c.equals("tpahere"), System.currentTimeMillis() + secs * 1000L));
                    m.msg(p, "Request sent to &f" + target.getName());
                    m.msg(target, "&f" + p.getName() + (c.equals("tpa") ? " &7wants to teleport to you." : " &7wants you to teleport to them.") + " &a/tpaccept &c/tpdeny");
                }
            }
            case "tpaccept", "tpdeny" -> {
                Request r = requests.remove(id);
                Player from = r == null ? null : Bukkit.getPlayer(r.from());
                if (from == null || System.currentTimeMillis() > r.expires()) m.msg(p, "&cNo active request.");
                else if (c.equals("tpdeny")) { m.msg(from, "&cRequest denied."); m.msg(p, "Denied."); }
                else { m.msg(p, "&aAccepted."); if (r.here()) teleport(p, from.getLocation()); else teleport(from, p.getLocation()); }
            }
            case "tpacancel" -> { requests.values().removeIf(r -> r.from().equals(id)); m.msg(p, "Requests cancelled."); }
            case "tptoggle" -> { boolean off = !m.data.getBoolean("tpoff." + id); m.data.set("tpoff." + id, off); m.msg(p, "TPA " + (off ? "&coff" : "&aon")); }
            case "back" -> { Location l = back.get(id); if (l == null) m.msg(p, "&cNowhere to go back to."); else teleport(p, l); }
            case "rtp" -> rtp(p);
            case "balance" -> {
                Player t = target == null ? p : target;
                m.msg(p, t.getName() + ": &a" + m.money(m.balance(t.getUniqueId())));
            }
            case "pay" -> {
                double v = a.length > 1 ? amount(a[1]) : -1;
                if (target == null || target == p || v < 0) m.msg(p, "/pay <player> <amount>");
                else if (m.balance(id) < v) m.msg(p, "&cNot enough money.");
                else { m.addMoney(id, -v); m.addMoney(target.getUniqueId(), v); m.msg(p, "Sent &a" + m.money(v)); m.msg(target, p.getName() + " paid you &a" + m.money(v)); }
            }
            case "baltop" -> {
                ConfigurationSection sec = m.data.getConfigurationSection("money");
                if (sec == null) m.msg(p, "No data yet.");
                else sec.getKeys(false).stream().sorted((x, y) -> Double.compare(sec.getDouble(y), sec.getDouble(x))).limit(10)
                    .forEach(k -> m.msg(p, "&f" + Bukkit.getOfflinePlayer(UUID.fromString(k)).getName() + " &a" + m.money(sec.getDouble(k))));
            }
            case "sell" -> sell(p, a.length > 0 && a[0].equalsIgnoreCase("all"));
            case "shop" -> menus.openShop(p);
            case "ah" -> {
                if (a.length == 2 && a[0].equalsIgnoreCase("sell")) menus.list(p, amount(a[1]));
                else menus.openAuction(p, 0);
            }
            case "daily" -> {
                if (ready(p, "daily", 24)) { double v = m.getConfig().getDouble("economy.daily"); m.addMoney(id, v); m.msg(p, "Daily reward: &a" + m.money(v)); }
            }
            case "kit" -> {
                var kits = m.getConfig().getConfigurationSection("kits");
                if (kits == null || !kits.contains(name)) m.msg(p, "Kits: &f" + (kits == null ? "none" : String.join(", ", kits.getKeys(false))));
                else if (ready(p, "kit-" + name, kits.getInt(name + ".cooldown-hours"))) {
                    for (String line : kits.getStringList(name + ".items")) {
                        String[] part = line.split(" ");
                        Material mat = Material.matchMaterial(part[0]);
                        if (mat != null) Main.give(p, new ItemStack(mat, Integer.parseInt(part[1])));
                    }
                    m.msg(p, "&aKit received.");
                }
            }
            case "msg", "reply" -> {
                Player t = c.equals("msg") ? target : Bukkit.getPlayer(replies.getOrDefault(id, id));
                int start = c.equals("msg") ? 1 : 0;
                if (t == null || t == p || a.length <= start) m.msg(p, "&cNo player or message.");
                else {
                    String text = String.join(" ", Arrays.copyOfRange(a, start, a.length));
                    p.sendMessage(Main.color("&8[&dto " + t.getName() + "&8] &f") + text);
                    t.sendMessage(Main.color("&8[&dfrom " + p.getName() + "&8] &f") + text);
                    replies.put(id, t.getUniqueId()); replies.put(t.getUniqueId(), id);
                }
            }
            case "craft" -> p.openWorkbench(null, true);
            case "enderchest" -> p.openInventory(p.getEnderChest());
            case "trash" -> p.openInventory(Bukkit.createInventory(null, 36, "Trash"));
            case "hat" -> {
                var inv = p.getInventory();
                ItemStack hand = inv.getItemInMainHand(), head = inv.getHelmet();
                if (head != null && head.containsEnchantment(org.bukkit.enchantments.Enchantment.BINDING_CURSE)) m.msg(p, "&cYour helmet is cursed.");
                else { inv.setHelmet(hand); inv.setItemInMainHand(head); }
            }
            case "ping" -> m.msg(p, "Ping: &a" + p.getPing() + "ms");
            case "afk" -> { boolean now = afk.add(id); if (!now) afk.remove(id); Bukkit.broadcastMessage(Main.color("&7* " + p.getName() + (now ? " is AFK" : " is back"))); }
            case "fly" -> { p.setAllowFlight(!p.getAllowFlight()); m.msg(p, "Fly: " + p.getAllowFlight()); }
            case "heal" -> { p.setHealth(p.getAttribute(Attribute.MAX_HEALTH).getValue()); p.setFoodLevel(20); p.setFireTicks(0); m.msg(p, "&aHealed."); }
            case "feed" -> { p.setFoodLevel(20); p.setSaturation(20); m.msg(p, "&aFed."); }
            case "god" -> { p.setInvulnerable(!p.isInvulnerable()); m.msg(p, "God: " + p.isInvulnerable()); }
            case "gm" -> {
                GameMode g = switch (name) { case "0", "s" -> GameMode.SURVIVAL; case "1", "c" -> GameMode.CREATIVE; case "2", "a" -> GameMode.ADVENTURE; case "3", "sp" -> GameMode.SPECTATOR; default -> null; };
                if (g == null) m.msg(p, "/gm <0|1|2|3>"); else p.setGameMode(g);
            }
            case "speed" -> {
                double v = a.length > 0 ? amount(a[0]) : -1;
                if (v < 0 || v > 10) m.msg(p, "/speed <1-10>");
                else if (p.isFlying()) p.setFlySpeed((float) v / 10); else p.setWalkSpeed((float) Math.min(1, v * 0.2));
            }
            case "repair" -> {
                ItemStack hand = p.getInventory().getItemInMainHand();
                if (hand.getItemMeta() instanceof Damageable d) { d.setDamage(0); hand.setItemMeta(d); m.msg(p, "&aRepaired."); }
            }
            case "invsee" -> { if (target != null) p.openInventory(target.getInventory()); else m.msg(p, "&cPlayer not found."); }
            case "day" -> p.getWorld().setTime(1000);
            case "night" -> p.getWorld().setTime(13000);
            case "sun" -> { p.getWorld().setStorm(false); p.getWorld().setThundering(false); }
            default -> {}
        }
        return true;
    }

    private boolean ready(Player p, String key, int hours) {
        String path = "cooldown." + p.getUniqueId() + "." + key;
        long left = m.data.getLong(path) - System.currentTimeMillis();
        if (left > 0) { m.msg(p, "&cWait " + left / 3600000 + "h " + left / 60000 % 60 + "m."); return false; }
        m.data.set(path, System.currentTimeMillis() + hours * 3600000L);
        return true;
    }

    private void sell(Player p, boolean all) {
        var inv = p.getInventory();
        double total = 0;
        int held = inv.getHeldItemSlot();
        for (int i = 0; i < 36; i++) {
            if (!all && i != held) continue;
            ItemStack it = inv.getItem(i);
            // Named/enchanted items are kept so nobody loses gear by accident
            if (it == null || it.hasItemMeta()) continue;
            double price = m.getConfig().getDouble("sell-prices." + it.getType().name());
            if (price <= 0) continue;
            total += price * it.getAmount();
            inv.setItem(i, null);
        }
        if (total > 0) { m.addMoney(p.getUniqueId(), total); m.msg(p, "Sold for &a" + m.money(total)); }
        else m.msg(p, "&cNothing sellable.");
    }

    private void rtp(Player p) {
        long now = System.currentTimeMillis();
        if (rtpCooldown.getOrDefault(p.getUniqueId(), 0L) > now) { m.msg(p, "&cRTP is cooling down."); return; }
        World w = Bukkit.getWorld(m.getConfig().getString("rtp.world", "world"));
        if (w == null) w = Bukkit.getWorlds().get(0);
        rtpCooldown.put(p.getUniqueId(), now + m.getConfig().getInt("rtp.cooldown-seconds") * 1000L);
        m.msg(p, "Finding a safe spot...");
        search(p, w, 0);
    }

    private void search(Player p, World w, int tries) {
        if (tries >= 15) { rtpCooldown.remove(p.getUniqueId()); m.msg(p, "&cNo safe spot found, try again."); return; }
        int min = m.getConfig().getInt("rtp.min"), max = Math.max(min + 1, m.getConfig().getInt("rtp.max"));
        var r = ThreadLocalRandom.current();
        int x = r.nextInt(min, max) * (r.nextBoolean() ? 1 : -1), z = r.nextInt(min, max) * (r.nextBoolean() ? 1 : -1);
        w.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk -> {
            var ground = w.getHighestBlockAt(x, z);
            Location to = ground.getLocation().add(0.5, 1, 0.5);
            Material t = ground.getType();
            if (t.isSolid() && t != Material.MAGMA_BLOCK && t != Material.CACTUS && !t.name().endsWith("LEAVES") && w.getWorldBorder().isInside(to)) teleport(p, to);
            else search(p, w, tries + 1);
        });
    }
}
