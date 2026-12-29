package me.sleepyempire;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

final class Menus implements Listener {
    private final Main m;
    private final NamespacedKey keyTag;

    private static final class Menu implements InventoryHolder {
        final String type; final int page;
        final Map<Integer, String> ids = new HashMap<>();
        Inventory inv;
        Menu(String type, int page) { this.type = type; this.page = page; }
        public Inventory getInventory() { return inv; }
    }

    Menus(Main main) { m = main; keyTag = new NamespacedKey(main, "cratekey"); }

    private Menu create(String type, int page, String title) {
        Menu menu = new Menu(type, page);
        menu.inv = Bukkit.createInventory(menu, 54, m.glow(title));
        return menu;
    }

    private static ItemStack tagged(ItemStack item, String... lore) {
        ItemStack copy = item.clone();
        var meta = copy.getItemMeta();
        List<String> lines = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
        for (String l : lore) lines.add(Main.color(l));
        meta.setLore(lines);
        copy.setItemMeta(meta);
        return copy;
    }

    // ---- shop ----
    void openShop(Player p) {
        Menu menu = create("shop", 0, "Shop");
        ConfigurationSection sec = m.getConfig().getConfigurationSection("shop");
        int slot = 0;
        if (sec != null) for (String k : sec.getKeys(false)) {
            Material mat = Material.matchMaterial(k);
            if (mat == null || slot >= 54) continue;
            menu.ids.put(slot, k);
            menu.inv.setItem(slot++, tagged(new ItemStack(mat, Math.min(16, mat.getMaxStackSize())), "&a" + m.money(sec.getDouble(k))));
        }
        p.openInventory(menu.inv);
    }

    // ---- auction house ----
    void list(Player p, double price) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        ConfigurationSection sec = m.data.getConfigurationSection("ah");
        long mine = sec == null ? 0 : sec.getKeys(false).stream().filter(k -> p.getUniqueId().toString().equals(sec.getString(k + ".seller"))).count();
        if (price < 0 || hand.getType().isAir()) { m.msg(p, "Hold an item: /ah sell <price>"); return; }
        if (mine >= m.getConfig().getInt("auction.max-listings")) { m.msg(p, "&cListing limit reached."); return; }
        String path = "ah." + UUID.randomUUID();
        m.data.set(path + ".seller", p.getUniqueId().toString());
        m.data.set(path + ".price", price);
        m.data.set(path + ".item", hand.clone());
        m.data.set(path + ".expires", System.currentTimeMillis() + m.getConfig().getInt("auction.hours") * 3600000L);
        p.getInventory().setItemInMainHand(null);
        m.save();
        m.msg(p, "&aListed for " + m.money(price));
    }

    void openAuction(Player p, int page) {
        Menu menu = create("ah", page, "Auction House");
        ConfigurationSection sec = m.data.getConfigurationSection("ah");
        List<String> ids = new ArrayList<>();
        if (sec != null) for (String k : sec.getKeys(false)) {
            // expired items are only visible to their seller, who can take them back
            boolean live = sec.getLong(k + ".expires") > System.currentTimeMillis();
            if (live || p.getUniqueId().toString().equals(sec.getString(k + ".seller"))) ids.add(k);
        }
        for (int i = 0; i < 45 && page * 45 + i < ids.size(); i++) {
            String k = ids.get(page * 45 + i);
            boolean own = p.getUniqueId().toString().equals(sec.getString(k + ".seller"));
            menu.ids.put(i, k);
            menu.inv.setItem(i, tagged(sec.getItemStack(k + ".item"), "&7Price: &a" + m.money(sec.getDouble(k + ".price")), own ? "&eClick to take back" : "&bClick to buy"));
        }
        if (page > 0) menu.inv.setItem(45, new ItemStack(Material.ARROW));
        if (ids.size() > (page + 1) * 45) menu.inv.setItem(53, new ItemStack(Material.ARROW));
        p.openInventory(menu.inv);
    }

    @EventHandler public void drag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    @EventHandler public void click(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu menu)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != menu.inv || !(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getSlot();
        String id = menu.ids.get(slot);
        if (menu.type.equals("shop") && id != null) {
            double price = m.getConfig().getDouble("shop." + id);
            if (m.balance(p.getUniqueId()) < price) { m.msg(p, "&cNot enough money."); return; }
            Material mat = Material.matchMaterial(id);
            m.addMoney(p.getUniqueId(), -price);
            for (int i = 0; i < 16; i++) Main.give(p, new ItemStack(mat));
            m.msg(p, "&aBought.");
        } else if (menu.type.equals("ah")) {
            if (slot == 45 && menu.page > 0) { later(() -> openAuction(p, menu.page - 1)); return; }
            if (slot == 53 && e.getCurrentItem() != null) { later(() -> openAuction(p, menu.page + 1)); return; }
            if (id == null) return;
            String path = "ah." + id;
            ItemStack item = m.data.getItemStack(path + ".item");
            if (item == null) { m.msg(p, "&cAlready gone."); later(() -> openAuction(p, 0)); return; }
            UUID seller = UUID.fromString(m.data.getString(path + ".seller"));
            double price = m.data.getDouble(path + ".price");
            if (!seller.equals(p.getUniqueId())) {
                if (m.data.getLong(path + ".expires") <= System.currentTimeMillis()) { m.msg(p, "&cExpired."); return; }
                if (m.balance(p.getUniqueId()) < price) { m.msg(p, "&cNot enough money."); return; }
                m.addMoney(p.getUniqueId(), -price);
                m.addMoney(seller, price);
                Player online = Bukkit.getPlayer(seller);
                if (online != null) m.msg(online, p.getName() + " bought your item for &a" + m.money(price));
            }
            m.data.set(path, null);
            Main.give(p, item);
            m.save();
            later(() -> openAuction(p, menu.page));
        }
    }

    private void later(Runnable r) { Bukkit.getScheduler().runTask(m, r); }

    // ---- crates ----
    static String blockKey(Block b) { return b.getWorld().getName() + "_" + b.getX() + "_" + b.getY() + "_" + b.getZ(); }

    ItemStack key(String type, int amount) {
        ItemStack item = new ItemStack(Material.TRIPWIRE_HOOK, amount);
        var meta = item.getItemMeta();
        meta.setDisplayName(Main.color(m.getConfig().getString("crates." + type + ".name", type) + " &fKey"));
        meta.getPersistentDataContainer().set(keyTag, PersistentDataType.STRING, type);
        item.setItemMeta(meta);
        return item;
    }

    private String keyType(ItemStack item) {
        return item == null || !item.hasItemMeta() ? null : item.getItemMeta().getPersistentDataContainer().get(keyTag, PersistentDataType.STRING);
    }

    @EventHandler public void interact(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        Block b = e.getClickedBlock();
        String crate = b == null ? null : m.data.getString("crates." + blockKey(b));
        if (crate == null) {
            if (keyType(e.getItem()) != null && e.getAction() == Action.RIGHT_CLICK_BLOCK) e.setCancelled(true); // keys can't be placed
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        e.setCancelled(true);
        ItemStack hand = p.getInventory().getItemInMainHand();
        List<String> rewards = m.getConfig().getStringList("crates." + crate + ".rewards");
        if (!crate.equals(keyType(hand))) { m.msg(p, "You need a &b" + crate + " &7key. Rewards: &f" + String.join(", ", rewards.stream().map(r -> r.substring(r.indexOf(' ') + 1)).toList())); return; }
        int total = rewards.stream().mapToInt(r -> Integer.parseInt(r.split(" ")[0])).sum();
        if (total <= 0) return;
        int roll = ThreadLocalRandom.current().nextInt(total);
        for (String r : rewards) {
            String[] part = r.split(" ");
            roll -= Integer.parseInt(part[0]);
            if (roll >= 0) continue;
            Material mat = part[1].equals("money") ? null : Material.matchMaterial(part[1]);
            if (mat == null && !part[1].equals("money")) { m.msg(p, "&cBad reward in config: " + r); return; }
            hand.setAmount(hand.getAmount() - 1);
            if (mat == null) m.addMoney(p.getUniqueId(), Double.parseDouble(part[2]));
            else Main.give(p, new ItemStack(mat, Integer.parseInt(part[2])));
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
            p.sendTitle(m.glow("YOU WON"), Main.color("&f" + part[2] + "x " + part[1].replace('_', ' ')), 5, 40, 10);
            return;
        }
    }
}
