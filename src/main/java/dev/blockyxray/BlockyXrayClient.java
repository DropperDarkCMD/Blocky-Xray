package dev.blockyxray;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

public class BlockyXrayClient implements ClientModInitializer {
    public static Config config;
    public static final List<KeyBinding> KEYS = new ArrayList<>();
    private static boolean openRequested;

    @Override
    public void onInitializeClient() {
        KeyBinding.Category cat = KeyBinding.Category.create(Identifier.of("blockyxray", "main"));
        KeyBinding toggle = key("toggle", GLFW.GLFW_KEY_F6, cat);
        KeyBinding gui = key("gui", GLFW.GLFW_KEY_F7, cat);
        KeyBinding preset = key("preset", GLFW.GLFW_KEY_UNKNOWN, cat);
        KeyBinding hide = key("hide", GLFW.GLFW_KEY_UNKNOWN, cat);
        KeyBinding range = key("range", GLFW.GLFW_KEY_UNKNOWN, cat);

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            // Config loads after all mods have registered their blocks.
            if (config == null) config = Config.load();
            while (toggle.wasPressed()) Xray.setEnabled(!Xray.isEnabled());
            while (gui.wasPressed()) openRequested = true;
            while (preset.wasPressed()) nextPreset(mc);
            while (hide.wasPressed()) { config.hideOthers = !config.hideOthers; changed(); }
            while (range.wasPressed()) {
                int next = Config.RANGES[0];
                for (int r : Config.RANGES) if (r > config.range) { next = r; break; }
                config.range = next;
                changed();
                if (mc.player != null) mc.player.sendMessage(Text.literal("Range: " + next + " chunks"), true);
            }
            if (openRequested) { openRequested = false; mc.setScreen(new XrayScreen()); }
            Xray.tick(mc);
        });
        ClientChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> Xray.unload(chunk.getPos()));
        WorldRenderEvents.BEFORE_DEBUG_RENDER.register(context -> { if (config != null) Xray.render(); });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> {
            for (String name : new String[]{"BlockyXray", "blockyxray"}) {
                LiteralArgumentBuilder<FabricClientCommandSource> root = literal(name)
                        .executes(c -> { openRequested = true; return 1; });
                root.then(sub("toggle", () -> Xray.setEnabled(!Xray.isEnabled()), "Toggled"));
                root.then(sub("enable", () -> Xray.setEnabled(true), "Enable requested"));
                root.then(sub("disable", () -> Xray.setEnabled(false), "Disabled"));
                root.then(sub("reload", () -> { config = Config.load(); Xray.refresh(); }, "Configuration reloaded"));
                root.then(sub("reset", () -> { config = Config.defaults(); changed(); }, "Configuration reset"));
                root.then(sub("allowserver", () -> {
                    var server = MinecraftClient.getInstance().getCurrentServerEntry();
                    if (server != null) { config.authorizedServers.add(server.address); config.save(); }
                }, "Server marked as authorized. Only do this if its rules allow X-ray."));
                dispatcher.register(root);
            }
        });
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> sub(String name, Runnable action, String reply) {
        return literal(name).executes(c -> {
            action.run();
            c.getSource().sendFeedback(Text.literal("[BlockyXray] " + reply));
            return 1;
        });
    }

    private static KeyBinding key(String name, int code, KeyBinding.Category cat) {
        KeyBinding k = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.blockyxray." + name, InputUtil.Type.KEYSYM, code, cat));
        KEYS.add(k);
        return k;
    }

    public static void changed() {
        config.save();
        Xray.refresh();
    }

    public static void nextPreset(MinecraftClient mc) {
        List<String> names = new ArrayList<>(config.presets.keySet());
        if (names.isEmpty()) return;
        config.preset = names.get((names.indexOf(config.preset) + 1) % names.size());
        config.blocks = Config.copy(config.presets.get(config.preset));
        changed();
        if (mc.player != null) mc.player.sendMessage(Text.literal("Preset: " + config.preset), true);
    }
}
