package io.github.y15173334444.csc_aviation.client;

import io.github.y15173334444.csc_aviation.rotor.BladeBase;
import io.github.y15173334444.csc_aviation.rotor.CyclicPitchMath;
import io.github.y15173334444.csc_aviation.rotor.RotorBaseManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.IntConsumer;

/**
 * 从箭头端看向输入端，图中箭头朝上。显示安装角，停机或高速时都可准确选取。
 * Look from the cap toward the input with the arrow up. Static mounts stay clickable at any RPM.
 */
final class BladeSelector extends AbstractWidget {
    private record Mark(int dx, int dy, int color, String number) {}
    private final Mark[] marks;
    private final int selected;
    private final IntConsumer onSelect;

    BladeSelector(int x, int y, int width, int height, List<BladeBase> bases, int selected, IntConsumer onSelect) {
        super(x, y, width, height, Component.translatable("gui.csc_aviation.rotor.blade", selected + 1));
        this.selected = selected;
        this.onSelect = onSelect;
        marks = new Mark[bases.size()];
        int reach = Math.max(1, Math.min(width, height) / 2 - 10);
        // 随总片数显示同一安装环，间距留给可点击的编号。 / Keep the labels on the automatic mounting ring.
        double distance = reach * CyclicPitchMath.mountRadius(bases.size())
            / CyclicPitchMath.mountRadius(RotorBaseManager.MAX_BASES);
        for (int i = 0; i < marks.length; i++) {
            BladeBase base = bases.get(i);
            marks[i] = new Mark((int) Math.round(distance * Math.cos(base.mountAngle)),
                (int) Math.round(distance * Math.sin(base.mountAngle)),
                base.assembled ? 0xFF71C7AC : base.hasStructure() ? 0xFF89BCF1 : 0xFFA1ACBD,
                Integer.toString(i + 1));
        }
    }

    // 点击重合点连续轮选。 / Repeated clicks cycle through coincident mounts.
    private int hit(double x, double y) {
        int best = -1;
        double limit = 10;
        for (int j = 1; j <= marks.length; j++) {
            int index = (selected + j) % marks.length;
            Mark point = marks[index];
            double distance = Math.hypot(x - getX() - width / 2 - point.dx, y - getY() - height / 2 - point.dy);
            if (distance < limit) {
                best = index;
                limit = distance;
            }
        }
        return best;
    }

    @Override
    public void onClick(double x, double y, int button) {
        int choice = hit(x, y);
        if (choice >= 0) onSelect.accept(choice);
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int cx = getX() + width / 2, cy = getY() + height / 2;
        int hover = hit(mouseX, mouseY);
        g.fill(getX(), getY() + 1, getX() + width, getY() + height - 1, 0xC018212B);
        int reach = Math.max(1, Math.min(width, height) / 2 - 10);
        for (int i = -reach; i <= reach; i += 4) {
            g.fill(cx + i, cy, cx + i + 1, cy + 1, 0xFF536070);
            g.fill(cx, cy + i, cx + 1, cy + i + 1, 0xFF536070);
        }
        for (Mark point : marks) {
            int n = Math.max(1, Math.max(Math.abs(point.dx), Math.abs(point.dy)));
            for (int step = 0; step <= n; step++) {
                int x = cx + point.dx * step / n, y = cy + point.dy * step / n;
                g.fill(x - 1, y - 1, x + 1, y + 1, point.color);
            }
        }
        g.fill(cx - 5, cy - 5, cx + 5, cy + 5, 0xFFCE8854);
        for (int j = 0; j < 4; j++) g.fill(cx - j, cy - 3 + j, cx + j + 1, cy - 2 + j, 0xFF241C19);
        for (int i = 1; i <= marks.length; i++) {
            int index = (selected + i) % marks.length;
            Mark point = marks[index];
            int x = cx + point.dx, y = cy + point.dy;
            int border = index == selected ? 0xFFFFCC6A : index == hover ? 0xFFFFFFFF : point.color;
            g.fill(x - 7, y - 7, x + 7, y + 7, border);
            g.fill(x - 6, y - 6, x + 6, y + 6, index == selected ? 0xFF68431F : 0xFF24303D);
            g.drawCenteredString(Minecraft.getInstance().font, point.number, x, y - 4, 0xFFFFFFFF);
        }
    }

    @Override protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
