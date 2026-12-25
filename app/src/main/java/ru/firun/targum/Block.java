package ru.firun.targum;

/** A piece of Hebrew text and where it sits on the screen, in pixels. */
final class Block {
    final String text;
    final int left, top, right, bottom;

    Block(String text, int left, int top, int right, int bottom) {
        this.text = text;
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }

    @Override public boolean equals(Object o) {
        if (!(o instanceof Block)) return false;
        Block b = (Block) o;
        return left == b.left && top == b.top && right == b.right && bottom == b.bottom
                && text.equals(b.text);
    }

    @Override public int hashCode() {
        return text.hashCode() * 31 + left * 17 + top;
    }
}
