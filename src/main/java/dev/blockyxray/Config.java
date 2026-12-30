package dev.blockyxray;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.Block;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

public class Config {
    public static final int[] RANGES = {1, 2, 4, 8, 12, 16, 20, 24, 28, 32};
    private static final Logger LOG = LoggerFactory.getLogger("BlockyXray");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("blockyxray.json");

    public static class Entry {
        public String block;
        public int color = 0xFFFFFF, opacity = 255, brightness = 100;
        public boolean enabled = true;

        public Entry() {}
        public Entry(String block) { this.block = block; this.color = defaultColor(block); }
        public Entry copy() {
            Entry e = new Entry();
            e.block = block; e.color = color; e.opacity = opacity;
            e.brightness = brightness; e.enabled = enabled;
            return e;
        }
        public Block resolve() {
            Identifier id = block == null ? null : Identifier.tryParse(block);
            return id != null && Registries.BLOCK.containsId(id) ? Registries.BLOCK.get(id) : null;
        }
        public int argb(float fade) {
            int r = Math.min(255, (color >> 16 & 255) * brightness / 100);
            int g = Math.min(255, (color >> 8 & 255) * brightness / 100);
            int b = Math.min(255, (color & 255) * brightness / 100);
            return (int) (opacity * fade) << 24 | r << 16 | g << 8 | b;
        }
    }

    public int range = 4, maxBoxes = 1500;
    public boolean hideOthers = false, fill = true, animations = true;
    public float lineWidth = 2f;
    public String preset = "Default Ores";
    public List<Entry> blocks = new ArrayList<>();
    public Map<String, List<Entry>> presets = new LinkedHashMap<>();
    public Set<String> authorizedServers = new LinkedHashSet<>();

    public static Config load() {
        if (Files.exists(FILE)) {
            try {
                Config c = GSON.fromJson(Files.readString(FILE), Config.class);
                if (c != null) return c.validate();
            } catch (Exception e) {
                LOG.warn("Corrupted config, backing up and restoring defaults", e);
            }
            try {
                Files.copy(FILE, FILE.resolveSibling("blockyxray.json.bak"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                LOG.warn("Could not back up config", e);
            }
        }
        Config c = defaults();
        c.save();
        return c;
    }

    public void save() {
        try {
            Path tmp = FILE.resolveSibling("blockyxray.json.tmp");
            Files.writeString(tmp, GSON.toJson(this));
            Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOG.error("Could not save config", e);
        }
    }

    public static Config defaults() {
        Config c = new Config();
        c.presets.put("Default Ores", pick(id -> id.endsWith("_ore") || id.endsWith(":ancient_debris")));
        c.presets.put("Diamonds", pick(id -> id.endsWith("diamond_ore")));
        c.presets.put("Ancient Debris", pick(id -> id.endsWith(":ancient_debris")));
        c.presets.put("Farming", pick(id -> id.matches(".*:(wheat|carrots|potatoes|beetroots|hay_block|melon|pumpkin|sugar_cane|nether_wart|farmland)")));
        c.presets.put("Building Materials", pick(id -> id.matches("minecraft:(bricks|stone_bricks|oak_planks|glass|quartz_block|obsidian)")));
        c.presets.put("Custom Blocks", new ArrayList<>());
        c.blocks = copy(c.presets.get("Default Ores"));
        return c;
    }

    public static List<Entry> copy(List<Entry> in) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : in) out.add(e.copy());
        return out;
    }

    private static List<Entry> pick(java.util.function.Predicate<String> test) {
        List<Entry> out = new ArrayList<>();
        for (Block b : Registries.BLOCK) {
            String id = Registries.BLOCK.getId(b).toString();
            if (test.test(id)) out.add(new Entry(id));
        }
        return out;
    }

    private Config validate() {
        range = Math.max(1, Math.min(32, range));
        maxBoxes = Math.max(100, Math.min(10000, maxBoxes));
        lineWidth = Float.isFinite(lineWidth) ? Math.max(1f, Math.min(6f, lineWidth)) : 2f;
        if (preset == null) preset = "Custom Blocks";
        if (authorizedServers == null) authorizedServers = new LinkedHashSet<>();
        if (presets == null || presets.isEmpty()) presets = defaults().presets;
        blocks = clean(blocks);
        presets.replaceAll((k, v) -> clean(v));
        return this;
    }

    // Entries for absent mods are kept so they return when the mod does.
    private static List<Entry> clean(List<Entry> list) {
        List<Entry> out = new ArrayList<>();
        if (list == null) return out;
        for (Entry e : list) {
            if (e == null || e.block == null) continue;
            e.color &= 0xFFFFFF;
            e.opacity = Math.max(20, Math.min(255, e.opacity));
            e.brightness = Math.max(25, Math.min(200, e.brightness));
            out.add(e);
        }
        return out;
    }

    public static int defaultColor(String id) {
        String[] names = {"deepslate_diamond", "diamond", "emerald", "nether_gold", "gold", "iron", "copper",
                "redstone", "lapis", "coal", "quartz", "ancient_debris", "hay"};
        int[] colors = {0x33EBFF, 0x33EBFF, 0x17DD62, 0xFFC125, 0xFFF000, 0xD8D8D8, 0xFF8C2A,
                0xFF0000, 0x1E46D2, 0x505050, 0xFFFFFF, 0x8B5A3C, 0xE8C43A};
        for (int i = 0; i < names.length; i++) if (id.contains(names[i])) return colors[i];
        Identifier parsed = Identifier.tryParse(id);
        int map = parsed == null ? 0 : Registries.BLOCK.get(parsed).getDefaultMapColor().color;
        return map == 0 ? 0xFF55FF : map;
    }
}
