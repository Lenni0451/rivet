package net.lenni0451.rivet.backend;

import net.lenni0451.rivet.math.Size;

public interface Texture {

    int width();

    int height();

    default Size size() {
        return new Size(this.width(), this.height());
    }

    Texture subTexture(final int x, final int y, final int width, final int height);

    default void close() {
    }

}
