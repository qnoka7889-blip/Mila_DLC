package com.example.examplemod.Module.imlp;

import com.example.examplemod.Module.Category;
import com.example.examplemod.Module.Module;
import com.example.examplemod.Setting.Setting;
import com.example.examplemod.Setting.SettingManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;

/**
 * ObjectsInfo — отображает время до исчезновения ловушек, пластов и т.д.
 * Определяет структуры по звуковым пакетам с сервера.
 *
 * Для полной работы нужен Mixin на обработку пакетов звука (SoundS2CPacket),
 * который вызывает ObjectsInfo.onSound(...).
 * Рендер тегов требует Mixin на HudRenderer или использование HudRenderCallback.
 */
public class ObjectsInfo extends Module {

    public enum DisplayMode {
        CIRCLE("Круг"),
        BAR("Полоска");
        final String name;
        DisplayMode(String n) { this.name = n; }
        @Override public String toString() { return name; }
    }

    public enum ObjType {
        TRAP_FT ("Трапка",   Items.NETHERITE_SCRAP, 15_000),
        DRAGON_FT("Драконка", Items.NETHERITE_SCRAP, 30_000),
        DRAGON_ST("Драконка", Items.NETHERITE_SCRAP, 60_000),
        PLAST_FT ("Пласт",    Items.DRIED_KELP,      20_000),
        PLAST_ST ("Пласт",    Items.DRIED_KELP,      60_000);

        public final String displayName;
        public final Item   icon;
        public final long   duration; // мс

        ObjType(String displayName, Item icon, long duration) {
            this.displayName = displayName;
            this.icon        = icon;
            this.duration    = duration;
        }
    }

    // Активные объекты: позиция → (тип, время появления)
    public static final Map<BlockPos, long[]> activeObjects  = new HashMap<>(); // long[0]=появление, long[1]=тип ordinal
    public static       ObjectsInfo           instance;

    private final Setting<DisplayMode> displayMode;

    public ObjectsInfo() {
        super("ObjectsInfo", GLFW.GLFW_KEY_UNKNOWN, Category.RENDER);
        displayMode = new Setting<>("Display", DisplayMode.BAR);
        SettingManager.register(this, displayMode);
        instance = this;
    }

    @Override public void onEnable()  { activeObjects.clear(); }
    @Override public void onDisable() { activeObjects.clear(); }

    /**
     * Вызывается из Mixin на SoundS2CPacket.
     * Пример вызова из миксина:
     *   ObjectsInfo inst = ObjectsInfo.instance;
     *   if (inst != null && inst.isToggled()) inst.onSound(soundId, x, y, z, volume, pitch);
     */
    public void onSound(String soundId, double x, double y, double z, float volume, float pitch) {
        BlockPos pos = new BlockPos((int)x, (int)y, (int)z);

        // Трапка (поршень)
        if ((soundId.equals("block.piston.contract") || soundId.equals("block.piston.extend"))
                && (volume == 0.5f || volume == 0.7f) && pitch == 0.5f) {
            activeObjects.put(pos, new long[]{ System.currentTimeMillis(), ObjType.TRAP_FT.ordinal() });
        }

        // Драконка (клыки призывателя)
        if (soundId.equals("entity.evoker_fangs.attack")
                && (volume == 0.5f || volume == 0.7f) && (pitch == 0.85f || pitch == 1.0f)) {
            activeObjects.put(pos, new long[]{ System.currentTimeMillis(), ObjType.DRAGON_FT.ordinal() });
        }

        // Пласт (наковальня)
        if (soundId.equals("block.anvil.place")
                && (volume == 0.5f || volume == 0.7f) && (pitch == 1.1f || pitch == 0.5f)) {
            activeObjects.put(pos, new long[]{ System.currentTimeMillis(), ObjType.PLAST_FT.ordinal() });
        }
    }

    @Override
    public void onUpdate() {

    }

    @Override
    public void onTick(MinecraftClient mc) {
        if (mc.player == null) return;
        // Удаляем устаревшие объекты
        activeObjects.entrySet().removeIf(entry -> {
            long[] data    = entry.getValue();
            ObjType type   = ObjType.values()[(int) data[1]];
            return System.currentTimeMillis() - data[0] > type.duration;
        });
    }

    /**
     * Рендер HUD-тегов над структурами.
     * Вызывается из HudRenderCallback или миксина.
     *
     * Пример подключения в главном инициализаторе:
     *   HudRenderCallback.EVENT.register((ctx, tickCounter) -> {
     *       ObjectsInfo inst = ObjectsInfo.instance;
     *       if (inst != null && inst.isToggled()) inst.renderHud(ctx);
     *   });
     */
    public void renderHud(net.minecraft.client.gui.DrawContext ctx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.world == null) return;

        int y = 40;
        for (Map.Entry<BlockPos, long[]> entry : activeObjects.entrySet()) {
            long[]  data     = entry.getValue();
            ObjType type     = ObjType.values()[(int) data[1]];
            long    elapsed  = System.currentTimeMillis() - data[0];
            long    remained = type.duration - elapsed;
            if (remained <= 0) continue;

            String text = type.displayName + " — " + String.format("%.1f сек", remained / 1000f);

            // Фон
            ctx.fill(6, y - 2, 10 + mc.textRenderer.getWidth(text), y + 10, 0xAA000000);
            // Текст
            ctx.drawText(mc.textRenderer, text, 8, y, 0xFFFFFFFF, true);

            // Полоска прогресса
            if (displayMode.getValue() == DisplayMode.BAR) {
                int barW = 100;
                int filled = (int)(barW * (1f - (float) elapsed / type.duration));
                ctx.fill(8, y + 11, 8 + barW, y + 14, 0xFF444444);
                ctx.fill(8, y + 11, 8 + filled, y + 14, 0xFF55FF55);
            }

            y += 20;
        }
    }

    public DisplayMode getDisplayMode() { return displayMode.getValue(); }
}
