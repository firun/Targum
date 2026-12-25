package ru.firun.targum;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Collects visible Hebrew text from the windows on screen through accessibility. */
final class ScreenReader {
    private static final int MAX_NODES = 4000;
    private static final int MIN_SIZE = 8;

    private final AccessibilityService service;
    private final Set<Block> found = new LinkedHashSet<Block>();
    private int visited;

    private ScreenReader(AccessibilityService service) {
        this.service = service;
    }

    /** @param onlyPackages packages to read, or null for every app except this one */
    static List<Block> read(AccessibilityService service, Set<String> onlyPackages) {
        ScreenReader reader = new ScreenReader(service);
        reader.readWindows(onlyPackages);
        return new ArrayList<Block>(reader.found);
    }

    /** Package of the app in front, or null. */
    static String frontPackage(AccessibilityService service) {
        for (AccessibilityWindowInfo w : service.getWindows()) {
            if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo root = w.getRoot();
            if (root != null && root.getPackageName() != null) return root.getPackageName().toString();
        }
        return null;
    }

    private void readWindows(Set<String> onlyPackages) {
        // Topmost window first. Text under a dialog or the keyboard must not be labelled.
        List<Rect> covered = new ArrayList<Rect>();
        for (AccessibilityWindowInfo w : service.getWindows()) {
            Rect bounds = new Rect();
            w.getBoundsInScreen(bounds);
            int type = w.getType();
            if (type == AccessibilityWindowInfo.TYPE_SYSTEM && w.isFocused()) return;
            if (type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) covered.add(bounds);
            if (type != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo root = w.getRoot();
            if (root != null) {
                String pkg = String.valueOf(root.getPackageName());
                boolean wanted = !pkg.equals(service.getPackageName())
                        && (onlyPackages == null || onlyPackages.contains(pkg));
                if (wanted) visit(root, bounds, covered, 0);
            }
            covered.add(bounds);
        }
    }

    /** Returns true when this node or something inside it contributed text. */
    private boolean visit(AccessibilityNodeInfo node, Rect window, List<Rect> covered, int depth) {
        if (++visited > MAX_NODES || depth > 80) return false;
        if (!node.isVisibleToUser() || node.isPassword()) return false;
        boolean inside = false;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) inside |= visit(child, window, covered, depth + 1);
        }
        if (inside) return true;
        // Never cover a field the user may be typing in.
        if (node.isEditable()) return false;
        CharSequence text = node.getText();
        if (!Hebrew.hasHebrew(text)) text = node.getContentDescription();
        if (!Hebrew.hasHebrew(text)) return false;

        Rect r = new Rect();
        node.getBoundsInScreen(r);
        if (!r.intersect(window) || r.width() < MIN_SIZE || r.height() < MIN_SIZE) return false;
        for (Rect c : covered) {
            if (c.contains(r.centerX(), r.centerY())) return false;
        }
        found.add(new Block(Hebrew.normalize(text), r.left, r.top, r.right, r.bottom));
        return true;
    }
}
