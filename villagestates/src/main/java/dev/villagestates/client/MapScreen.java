package dev.villagestates.client;

import dev.villagestates.Net;
import dev.villagestates.sim.World;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Глобальная карта: тащить мышью, колесо меняет масштаб. */
public final class MapScreen extends Screen {
    private final Net.MapData data;
    private double centerX;
    private double centerZ;
    /** Пикселей на блок. */
    private double scale = 0.25;
    private boolean placed = false;

    public MapScreen(Net.MapData data) {
        super(Component.literal("Карта государств"));
        this.data = data;
    }

    @Override
    protected void init() {
        if (!placed && minecraft != null && minecraft.player != null) {
            centerX = minecraft.player.getX();
            centerZ = minecraft.player.getZ();
            placed = true;
        }
    }

    private int screenX(double x) {
        return (int) Math.round(width / 2.0 + (x - centerX) * scale);
    }

    private int screenY(double z) {
        return (int) Math.round(height / 2.0 + (z - centerZ) * scale);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.fill(0, 0, width, height, 0xE0101820);

        Net.Entry hovered = null;
        for (Net.Entry e : data.entries()) {
            // Те же границы чанков, что и на сервере.
            int cx = e.x() >> 4, cz = e.z() >> 4;
            int x0 = screenX((cx - e.radius()) * 16), y0 = screenY((cz - e.radius()) * 16);
            int x1 = screenX((cx + e.radius() + 1) * 16), y1 = screenY((cz + e.radius() + 1) * 16);
            int color = World.color(e.realm());
            g.fill(x0, y0, x1, y1, 0x70000000 | color);
            g.renderOutline(x0, y0, x1 - x0, y1 - y0, e.enemy() ? 0xFFFF2020 : 0xFF000000 | color);
            g.fill(screenX(e.x()) - 2, screenY(e.z()) - 2, screenX(e.x()) + 2, screenY(e.z()) + 2, 0xFFFFFFFF);
            g.drawCenteredString(font, e.name(), screenX(e.x()), screenY(e.z()) + 4, 0xFFFFFF);
            if (mouseX >= x0 && mouseX < x1 && mouseY >= y0 && mouseY < y1) hovered = e;
        }

        if (minecraft != null && minecraft.player != null) {
            int px = screenX(minecraft.player.getX()), py = screenY(minecraft.player.getZ());
            g.fill(px - 3, py - 1, px + 4, py + 2, 0xFFFFFF00);
            g.fill(px - 1, py - 3, px + 2, py + 4, 0xFFFFFF00);
        }

        g.drawString(font, "День " + data.day() + " · " + data.era(), 8, 8, 0xFFD070);
        g.drawString(font, "Моё государство: " + (data.myRealm().isEmpty() ? "нет" : data.myRealm()), 8, 20, 0xFFFFFF);
        int line = 36;
        for (String war : data.wars()) {
            g.drawString(font, "Война: " + war, 8, line, 0xFF6060);
            line += 11;
            if (line > height - 30) break;
        }
        if (data.entries().isEmpty()) {
            g.drawCenteredString(font, "Пока не открыто ни одной деревни", width / 2, height / 2 - 20, 0xAAAAAA);
        }
        g.drawString(font, "Тащи мышью · колесо — масштаб · жёлтый крест — ты", 8, height - 12, 0x999999);

        if (hovered != null) {
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal(hovered.name() + " (" + hovered.culture() + ")"));
            tip.add(Component.literal("Государство: " + hovered.realm()));
            tip.add(Component.literal("Власть: " + hovered.government()));
            tip.add(Component.literal("Жителей: " + hovered.population() + ", войско: " + hovered.military()));
            tip.add(Component.literal("x=" + hovered.x() + " z=" + hovered.z()));
            g.renderComponentTooltip(font, tip, mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        centerX -= dragX / scale;
        centerZ -= dragY / scale;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scale = Math.max(0.02, Math.min(2, scale * (scrollY > 0 ? 1.25 : 0.8)));
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
