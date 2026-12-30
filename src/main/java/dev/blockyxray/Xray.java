package dev.blockyxray;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.DrawStyle;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.debug.gizmo.GizmoDrawing;

import java.util.*;

/** Scans loaded chunks within a per-tick time budget and draws the results. */
public final class Xray {
    /** Read by chunk-building threads. Null means normal rendering. */
    public static volatile Set<Block> visibleWhileHiding;

    private record Hit(BlockPos pos, Config.Entry entry) {}

    private static final Map<Long, List<Hit>> CHUNKS = new HashMap<>();
    private static final ArrayDeque<ChunkPos> QUEUE = new ArrayDeque<>();
    private static final Map<Block, Config.Entry> ACTIVE = new HashMap<>();
    private static List<Hit> drawn = List.of();
    private static Object lastWorld;
    private static boolean enabled;
    private static float fade;
    private static long lastFrame;
    private static int ticks, cooldown;
    public static long lastScanNanos;

    public static boolean isEnabled() { return enabled; }
    public static int visibleCount() { return drawn.size(); }

    public static boolean allowed(MinecraftClient mc) {
        if (mc.isInSingleplayer()) return true;
        var server = mc.getCurrentServerEntry();
        return server != null && BlockyXrayClient.config.authorizedServers.contains(server.address);
    }

    public static void setEnabled(boolean on) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (on && (mc.world == null || !allowed(mc))) {
            if (mc.player != null) mc.player.sendMessage(Text.literal(
                    "BlockyXray is off here. If this server permits it, run /BlockyXray allowserver"), false);
            return;
        }
        if (enabled == on) return;
        enabled = on;
        refresh();
        if (mc.player != null) mc.player.sendMessage(Text.literal("BlockyXray " + (on ? "enabled" : "disabled")), true);
    }

    /** Call after any change to blocks, range or hiding. */
    public static void refresh() {
        MinecraftClient mc = MinecraftClient.getInstance();
        ACTIVE.clear();
        for (Config.Entry e : BlockyXrayClient.config.blocks) {
            Block b = e.resolve();
            if (e.enabled && b != null && !b.getDefaultState().isAir()) ACTIVE.put(b, e);
        }
        CHUNKS.clear();
        QUEUE.clear();
        drawn = List.of();
        cooldown = 0;
        Set<Block> next = enabled && BlockyXrayClient.config.hideOthers ? Set.copyOf(ACTIVE.keySet()) : null;
        if (!Objects.equals(next, visibleWhileHiding)) {
            visibleWhileHiding = next;
            if (mc.world != null) mc.worldRenderer.reload();
        }
    }

    public static void unload(ChunkPos pos) { CHUNKS.remove(pos.toLong()); }

    public static void tick(MinecraftClient mc) {
        if (mc.world != lastWorld) {
            lastWorld = mc.world;
            enabled = false;
            fade = 0;
            refresh();
        }
        if (!enabled || mc.world == null || mc.player == null) return;
        if (!allowed(mc)) { setEnabled(false); return; }

        ChunkPos center = mc.player.getChunkPos();
        if (QUEUE.isEmpty() && --cooldown <= 0) {
            int r = BlockyXrayClient.config.range;
            List<ChunkPos> order = new ArrayList<>();
            for (int x = -r; x <= r; x++)
                for (int z = -r; z <= r; z++) order.add(new ChunkPos(center.x + x, center.z + z));
            order.sort(Comparator.comparingInt(p -> (p.x - center.x) * (p.x - center.x) + (p.z - center.z) * (p.z - center.z)));
            QUEUE.addAll(order);
            CHUNKS.keySet().removeIf(k -> Math.abs(ChunkPos.getPackedX(k) - center.x) > r
                    || Math.abs(ChunkPos.getPackedZ(k) - center.z) > r);
            cooldown = 40;
        }

        long start = System.nanoTime();
        while (!QUEUE.isEmpty() && System.nanoTime() - start < 2_000_000L) scan(mc, QUEUE.poll());
        lastScanNanos = System.nanoTime() - start;

        if (++ticks % 10 == 0) {
            List<Hit> all = new ArrayList<>();
            CHUNKS.values().forEach(all::addAll);
            all.sort(Comparator.comparingDouble(h -> mc.player.squaredDistanceTo(
                    h.pos.getX(), h.pos.getY(), h.pos.getZ())));
            drawn = List.copyOf(all.subList(0, Math.min(all.size(), BlockyXrayClient.config.maxBoxes)));
        }
    }

    private static void scan(MinecraftClient mc, ChunkPos pos) {
        Chunk chunk = mc.world.getChunkManager().getChunk(pos.x, pos.z, ChunkStatus.FULL, false);
        if (chunk == null) { CHUNKS.remove(pos.toLong()); return; }
        List<Hit> hits = new ArrayList<>();
        ChunkSection[] sections = chunk.getSectionArray();
        int cap = BlockyXrayClient.config.maxBoxes;
        for (int i = 0; i < sections.length && hits.size() < cap; i++) {
            ChunkSection s = sections[i];
            if (s.isEmpty() || !s.hasAny(state -> ACTIVE.containsKey(state.getBlock()))) continue;
            int baseY = chunk.sectionIndexToCoord(i) << 4;
            for (int x = 0; x < 16; x++)
                for (int y = 0; y < 16; y++)
                    for (int z = 0; z < 16 && hits.size() < cap; z++) {
                        BlockState state = s.getBlockState(x, y, z);
                        Config.Entry e = ACTIVE.get(state.getBlock());
                        if (e != null) hits.add(new Hit(new BlockPos(pos.getStartX() + x, baseY + y, pos.getStartZ() + z), e));
                    }
        }
        CHUNKS.put(pos.toLong(), hits);
    }

    public static void render() {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        if (!enabled) { fade = 0; return; }
        Config c = BlockyXrayClient.config;
        fade = c.animations ? Math.min(1f, fade + dt * 4f) : 1f;
        for (Hit h : drawn) {
            int color = h.entry.argb(fade);
            DrawStyle style = c.fill
                    ? DrawStyle.filledAndStroked(color, c.lineWidth, color & 0xFFFFFF | (color >>> 26) << 24)
                    : DrawStyle.stroked(color, c.lineWidth);
            GizmoDrawing.box(h.pos, style).ignoreOcclusion();
        }
    }
}
