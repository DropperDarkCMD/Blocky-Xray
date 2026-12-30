package dev.blockyxray;

import net.minecraft.block.Block;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.awt.Color;
import java.util.*;
import java.util.function.IntConsumer;

public class XrayScreen extends Screen {
    private enum Page { DASHBOARD, XRAY, BLOCKS, COLORS, CHUNKS, PRESETS, SETTINGS, PICKER }
    private static final String[] NAV = {"Dashboard", "Xray", "Blocks", "Colors", "Chunks", "Presets", "Settings"};
    private static final String[] CATEGORIES = {"All", "Ores", "Natural", "Nether", "End", "Building",
            "Farming", "Utility", "Decorative", "Modded"};
    private static final int ACCENT = 0xFF4DE1FF, TEXT = 0xFFEAF0F6, DIM = 0xFF8A94A6;

    private record Area(int x, int y, int w, int h, IntConsumer click, boolean drag) {
        boolean has(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final List<Area> areas = new ArrayList<>();
    private final Config cfg = BlockyXrayClient.config;
    private Page page = Page.DASHBOARD;
    private Config.Entry selected;
    private Area dragging;
    private KeyBinding rebinding;
    private String query = "", category = "All", presetName = "";
    private int scroll, left, top, w, h, mouseX, mouseY;
    private double dragY;
    private TextFieldWidget hex;
    private String foundKey;
    private List<Block> found = List.of();

    public XrayScreen() { super(Text.literal("BlockyXray")); }

    @Override
    protected void init() {
        w = Math.min(440, width - 8);
        h = Math.min(250, height - 8);
        left = (width - w) / 2;
        top = (height - h) / 2;
        hex = null;
        if (page == Page.PICKER || page == Page.BLOCKS) {
            field(query, "Search blocks...", 130, s -> { query = s; scroll = 0; });
        } else if (page == Page.PRESETS) {
            field(presetName, "New preset name", 130, s -> presetName = s);
        } else if (page == Page.COLORS && selected != null) {
            hex = field(String.format("#%06X", selected.color), "#RRGGBB", 70, s -> {
                String v = s.replace("#", "");
                if (v.matches("[0-9a-fA-F]{6}")) {
                    int rgb = Integer.parseInt(v, 16);
                    if (rgb != selected.color) { selected.color = rgb; cfg.save(); }
                }
            });
        }
    }

    private TextFieldWidget field(String value, String hint, int width, java.util.function.Consumer<String> listener) {
        TextFieldWidget f = new TextFieldWidget(textRenderer, left + 90, top + 26, width, 16, Text.literal(hint));
        f.setPlaceholder(Text.literal(hint));
        f.setText(value);
        f.setChangedListener(listener);
        return addDrawableChild(f);
    }

    private void go(Page next) {
        page = next;
        scroll = 0;
        clearAndInit();
    }

    private void panel(DrawContext g, int x, int y, int pw, int ph, int color) {
        g.fill(x + 2, y, x + pw - 2, y + ph, color);
        g.fill(x, y + 2, x + 2, y + ph - 2, color);
        g.fill(x + pw - 2, y + 2, x + pw, y + ph - 2, color);
    }

    private void text(DrawContext g, String s, int x, int y, int color) {
        g.drawTextWithShadow(textRenderer, s, x, y, color);
    }

    private void button(DrawContext g, String label, int x, int y, int bw, boolean on, Runnable action) {
        Area a = new Area(x, y, bw, 15, mx -> action.run(), false);
        areas.add(a);
        panel(g, x, y, bw, 15, a.has(mouseX, mouseY) ? 0xFF2E3A4E : on ? 0xFF1F4A5A : 0xFF202634);
        text(g, textRenderer.trimToWidth(label, bw - 6), x + 4, y + 4, on ? ACCENT : TEXT);
    }

    private void slider(DrawContext g, String label, int x, int y, int sw, int min, int max, int value, IntConsumer set) {
        text(g, label + ": " + value, x, y, DIM);
        panel(g, x, y + 11, sw, 5, 0xFF2A3140);
        g.fill(x, y + 11, x + (value - min) * sw / (max - min), y + 16, ACCENT);
        areas.add(new Area(x, y + 9, sw + 1, 9,
                mx -> set.accept(Math.max(min, Math.min(max, min + Math.round((mx - x) * (max - min) / (float) sw)))), true));
    }

    @Override
    public void renderBackground(DrawContext g, int mx, int my, float delta) {
        g.fillGradient(0, 0, width, height, 0x99070A10, 0xCC0B1020);
    }

    @Override
    public void render(DrawContext g, int mx, int my, float delta) {
        mouseX = mx;
        mouseY = my;
        areas.clear();
        panel(g, left, top, w, h, 0xF0121620);
        panel(g, left + 3, top + 3, 80, h - 6, 0xFF171C28);
        text(g, "BlockyXray", left + 10, top + 9, ACCENT);
        for (int i = 0; i < NAV.length; i++) {
            Page p = Page.values()[i];
            button(g, NAV[i], left + 7, top + 25 + i * 19, 72, page == p, () -> go(p));
        }
        int x = left + 90, y = top + 9, cw = w - 98;
        text(g, page == Page.PICKER ? "Add Block" : NAV[page.ordinal()], x, y, TEXT);

        switch (page) {
            case DASHBOARD -> {
                String[] rows = {
                        "Status: " + (Xray.isEnabled() ? "ON" : "OFF"),
                        "Selected blocks: " + cfg.blocks.stream().filter(e -> e.enabled).count(),
                        "Chunk range: " + cfg.range,
                        "Preset: " + cfg.preset,
                        "Highlights drawn: " + Xray.visibleCount() + " / " + cfg.maxBoxes,
                        String.format("Last scan slice: %.2f ms", Xray.lastScanNanos / 1e6),
                        "FPS: " + client.getCurrentFps()};
                for (int i = 0; i < rows.length; i++) text(g, rows[i], x, y + 22 + i * 14, i == 0 ? ACCENT : TEXT);
            }
            case XRAY -> {
                button(g, "X-ray: " + (Xray.isEnabled() ? "ON" : "OFF"), x, y + 20, 150, Xray.isEnabled(),
                        () -> Xray.setEnabled(!Xray.isEnabled()));
                button(g, "Hide other blocks: " + onOff(cfg.hideOthers), x, y + 40, 150, cfg.hideOthers,
                        () -> { cfg.hideOthers = !cfg.hideOthers; BlockyXrayClient.changed(); });
                button(g, "Filled boxes: " + onOff(cfg.fill), x, y + 60, 150, cfg.fill,
                        () -> { cfg.fill = !cfg.fill; cfg.save(); });
                slider(g, "Line width", x, y + 84, 150, 1, 6, (int) cfg.lineWidth,
                        v -> { cfg.lineWidth = v; cfg.save(); });
            }
            case BLOCKS -> {
                button(g, "+ Add Block", x + 136, y + 18, 80, false, () -> { query = ""; go(Page.PICKER); });
                List<Config.Entry> list = cfg.blocks.stream().filter(e -> matches(e.block)).toList();
                int rows = (h - 56) / 18;
                scroll = Math.max(0, Math.min(scroll, list.size() - rows));
                for (int i = 0; i < rows && i + scroll < list.size(); i++) {
                    Config.Entry e = list.get(i + scroll);
                    int ry = top + 48 + i * 18;
                    Block b = e.resolve();
                    if (b != null) g.drawItem(new ItemStack(b.asItem()), x, ry - 1);
                    g.fill(x + 19, ry + 2, x + 29, ry + 12, 0xFF000000 | e.color);
                    text(g, textRenderer.trimToWidth(b == null ? e.block : b.getName().getString(), cw - 140), x + 34, ry + 3, TEXT);
                    button(g, onOff(e.enabled), x + cw - 98, ry, 28, e.enabled,
                            () -> { e.enabled = !e.enabled; BlockyXrayClient.changed(); });
                    button(g, "Edit", x + cw - 66, ry, 30, false, () -> { selected = e; go(Page.COLORS); });
                    button(g, "X", x + cw - 32, ry, 16, false, () -> { cfg.blocks.remove(e); BlockyXrayClient.changed(); });
                }
            }
            case PICKER -> {
                button(g, category, x + 136, y + 18, 80, true, () -> {
                    category = CATEGORIES[(Arrays.asList(CATEGORIES).indexOf(category) + 1) % CATEGORIES.length];
                    scroll = 0;
                });
                if (!(query + "|" + category).equals(foundKey)) {
                    foundKey = query + "|" + category;
                    found = Registries.BLOCK.stream()
                            .filter(b -> !b.getDefaultState().isAir())
                            .filter(b -> matches(Registries.BLOCK.getId(b).toString()))
                            .filter(b -> inCategory(Registries.BLOCK.getId(b).toString())).toList();
                }
                int rows = (h - 56) / 18;
                scroll = Math.max(0, Math.min(scroll, found.size() - rows));
                for (int i = 0; i < rows && i + scroll < found.size(); i++) {
                    Block b = found.get(i + scroll);
                    String id = Registries.BLOCK.getId(b).toString();
                    int ry = top + 48 + i * 18;
                    g.drawItem(new ItemStack(b.asItem()), x, ry - 1);
                    button(g, b.getName().getString() + "  (" + id + ")", x + 20, ry, cw - 22, false, () -> {
                        selected = cfg.blocks.stream().filter(e -> e.block.equals(id)).findFirst().orElse(null);
                        if (selected == null) {
                            selected = new Config.Entry(id);
                            cfg.blocks.add(selected);
                            BlockyXrayClient.changed();
                        }
                        go(Page.COLORS);
                    });
                }
            }
            case COLORS -> colors(g, x, y);
            case CHUNKS -> {
                slider(g, "Range (chunks)", x, y + 22, cw - 10, 1, 32, cfg.range, v -> {
                    if (v != cfg.range) { cfg.range = v; BlockyXrayClient.changed(); }
                });
                for (int i = 0; i < Config.RANGES.length; i++) {
                    int r = Config.RANGES[i];
                    button(g, String.valueOf(r), x + (i % 5) * 34, y + 48 + (i / 5) * 19, 30, cfg.range == r,
                            () -> { cfg.range = r; BlockyXrayClient.changed(); });
                }
                text(g, "Preview: " + (cfg.range * 2 + 1) + " x " + (cfg.range * 2 + 1) + " chunk area", x, y + 92, TEXT);
                text(g, "Only chunks the client has loaded are scanned.", x, y + 106, DIM);
                text(g, "Render distance here: " + client.options.getViewDistance().getValue(), x, y + 120, DIM);
            }
            case PRESETS -> {
                button(g, "Save current", x + 136, y + 18, 80, false, () -> {
                    String n = presetName.trim().isEmpty() ? "Custom Blocks" : presetName.trim();
                    cfg.presets.put(n, Config.copy(cfg.blocks));
                    cfg.preset = n;
                    cfg.save();
                });
                List<String> names = new ArrayList<>(cfg.presets.keySet());
                int rows = (h - 56) / 18;
                scroll = Math.max(0, Math.min(scroll, names.size() - rows));
                for (int i = 0; i < rows && i + scroll < names.size(); i++) {
                    String n = names.get(i + scroll);
                    int ry = top + 48 + i * 18;
                    button(g, n + " (" + cfg.presets.get(n).size() + ")", x, ry, cw - 50, n.equals(cfg.preset), () -> {
                        cfg.preset = n;
                        cfg.blocks = Config.copy(cfg.presets.get(n));
                        selected = null;
                        BlockyXrayClient.changed();
                    });
                    button(g, "Delete", x + cw - 46, ry, 42, false, () -> { cfg.presets.remove(n); cfg.save(); });
                }
            }
            case SETTINGS -> {
                for (int i = 0; i < BlockyXrayClient.KEYS.size(); i++) {
                    KeyBinding k = BlockyXrayClient.KEYS.get(i);
                    int ry = y + 18 + i * 18;
                    text(g, Text.translatable(k.getId()).getString(), x, ry + 4, TEXT);
                    button(g, rebinding == k ? "Press a key..." : k.getBoundKeyLocalizedText().getString(),
                            x + 140, ry, 90, rebinding == k, () -> rebinding = k);
                }
                button(g, "Animations: " + onOff(cfg.animations), x, y + 112, 110, cfg.animations,
                        () -> { cfg.animations = !cfg.animations; cfg.save(); });
                slider(g, "Max highlights", x, y + 134, 150, 100, 10000, cfg.maxBoxes,
                        v -> { cfg.maxBoxes = v; cfg.save(); });
            }
        }
        super.render(g, mx, my, delta);
    }

    private void colors(DrawContext g, int x, int y) {
        if (selected == null) {
            text(g, "Choose Edit on a block in Blocks.", x, y + 24, DIM);
            return;
        }
        Config.Entry e = selected;
        Block b = e.resolve();
        text(g, b == null ? e.block : b.getName().getString(), x + 80, y + 21, TEXT);
        float[] hsb = Color.RGBtoHSB(e.color >> 16 & 255, e.color >> 8 & 255, e.color & 255, null);
        // Saturation/value picker with a hue bar under it.
        int px = x, py = y + 38, size = 96;
        for (int i = 0; i < size; i += 4)
            for (int j = 0; j < size; j += 4)
                g.fill(px + i, py + j, px + i + 4, py + j + 4,
                        Color.HSBtoRGB(hsb[0], i / (float) size, 1 - j / (float) size));
        for (int i = 0; i < size; i += 2)
            g.fill(px + i, py + size + 4, px + i + 2, py + size + 14, Color.HSBtoRGB(i / (float) size, 1, 1));
        areas.add(new Area(px, py, size, size, mx -> setColor(Color.HSBtoRGB(hsb[0],
                clamp((mx - px) / (float) size), 1 - clamp((float) (dragY - py) / size))), true));
        areas.add(new Area(px, py + size + 4, size, 10, mx -> setColor(Color.HSBtoRGB(
                clamp((mx - px) / (float) size), Math.max(0.5f, hsb[1]), Math.max(0.5f, hsb[2]))), true));

        int sx = x + 108, sw = Math.max(80, left + w - 12 - sx);
        String[] names = {"Red", "Green", "Blue"};
        for (int i = 0; i < 3; i++) {
            int shift = 16 - i * 8;
            slider(g, names[i], sx, py + i * 20, sw, 0, 255, e.color >> shift & 255,
                    v -> setColor(e.color & ~(255 << shift) | v << shift));
        }
        slider(g, "Opacity", sx, py + 60, sw, 20, 255, e.opacity, v -> { e.opacity = v; cfg.save(); });
        slider(g, "Brightness %", sx, py + 80, sw, 25, 200, e.brightness, v -> { e.brightness = v; cfg.save(); });
        g.fill(sx, py + 102, sx + 24, py + 117, e.argb(1f));
        button(g, "Reset", sx + 30, py + 102, 40, false, () -> {
            e.opacity = 255;
            e.brightness = 100;
            e.enabled = true;
            setColor(Config.defaultColor(e.block));
        });
        button(g, "Done", sx + 74, py + 102, 40, false, () -> go(Page.BLOCKS));
    }

    private void setColor(int rgb) {
        selected.color = rgb & 0xFFFFFF;
        if (hex != null) hex.setText(String.format("#%06X", selected.color));
        cfg.save();
    }

    private static float clamp(float v) { return Math.max(0, Math.min(1, v)); }
    private static String onOff(boolean b) { return b ? "ON" : "OFF"; }

    private boolean matches(String id) {
        String q = query.toLowerCase(Locale.ROOT).trim();
        Config.Entry probe = new Config.Entry();
        probe.block = id;
        Block b = probe.resolve();
        return q.isEmpty() || id.contains(q.replace(' ', '_'))
                || b != null && b.getName().getString().toLowerCase(Locale.ROOT).contains(q);
    }

    private boolean inCategory(String id) {
        return switch (category) {
            case "Ores" -> id.endsWith("_ore") || id.endsWith("ancient_debris");
            case "Natural" -> id.matches(".*(stone|dirt|grass|sand|gravel|log|leaves|deepslate|ice|snow|clay|moss|tuff|granite|diorite|andesite|flower).*");
            case "Nether" -> id.matches(".*(nether|soul|basalt|blackstone|crimson|warped|glowstone|magma|ancient).*");
            case "End" -> id.matches(".*(end_|purpur|chorus|shulker|dragon).*");
            case "Building" -> id.matches(".*(planks|brick|concrete|terracotta|glass|quartz|stairs|slab|wall).*");
            case "Farming" -> id.matches(".*(wheat|carrot|potato|beetroot|hay|melon|pumpkin|cane|wart|farmland|crop|composter|cocoa).*");
            case "Utility" -> id.matches(".*(chest|furnace|table|anvil|barrel|hopper|beacon|bed|dispenser|dropper|spawner|smoker|loom|cauldron).*");
            case "Decorative" -> id.matches(".*(wool|carpet|banner|candle|lantern|torch|pot|head|sign|pane|froglight).*");
            case "Modded" -> !id.startsWith("minecraft:");
            default -> true;
        };
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (super.mouseClicked(click, doubled)) return true;
        if (click.button() != 0) return false;
        for (Area a : areas) {
            if (a.has(click.x(), click.y())) {
                dragging = a.drag ? a : null;
                dragY = click.y();
                a.click.accept((int) click.x());
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(Click click, double dx, double dy) {
        if (dragging == null) return super.mouseDragged(click, dx, dy);
        dragY = click.y();
        dragging.click.accept((int) click.x());
        return true;
    }

    @Override
    public boolean mouseReleased(Click click) {
        dragging = null;
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        scroll = Math.max(0, scroll - (int) Math.signum(vertical) * 3);
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (rebinding != null) {
            rebinding.setBoundKey(input.key() == GLFW.GLFW_KEY_ESCAPE
                    ? InputUtil.UNKNOWN_KEY : InputUtil.fromKeyCode(input));
            KeyBinding.updateKeysByCode();
            client.options.write();
            rebinding = null;
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean shouldPause() { return false; }
}
