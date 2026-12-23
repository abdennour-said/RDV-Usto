package ui.common;

import javax.swing.BoxLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Insets;

/**
 * A BoxLayout that also works right-to-left. A vertical box places narrow parts on the left; in Arabic
 * they belong on the right. This layout lays everything out exactly as in French, then mirrors each
 * part's horizontal position when the container is right-to-left. Full-width parts do not move.
 */
public class RtlBoxLayout extends BoxLayout {
    private final int axis;

    public RtlBoxLayout(Container target, int axis) {
        super(target, axis);
        this.axis = axis;
    }

    @Override public void layoutContainer(Container target) {
        super.layoutContainer(target);
        if (target.getComponentOrientation().isLeftToRight()) return;
        if (axis != Y_AXIS && axis != PAGE_AXIS) return;       // LINE_AXIS rows already follow the direction
        Insets in = target.getInsets();
        int left = in.left, right = target.getWidth() - in.right;
        for (Component c : target.getComponents()) {
            c.setLocation(left + right - c.getX() - c.getWidth(), c.getY());
        }
    }
}
