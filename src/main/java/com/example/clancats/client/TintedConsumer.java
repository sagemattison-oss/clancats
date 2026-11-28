package com.example.clancats.client;

import net.minecraft.client.render.VertexConsumer;

/** Multiplies every vertex color by an RGB tint before passing it on. Used to recolor the vanilla cat texture. */
final class TintedConsumer implements VertexConsumer {
    private final VertexConsumer delegate;
    private final int r;
    private final int g;
    private final int b;

    TintedConsumer(VertexConsumer delegate, int rgb) {
        this.delegate = delegate;
        this.r = (rgb >> 16) & 0xFF;
        this.g = (rgb >> 8) & 0xFF;
        this.b = rgb & 0xFF;
    }

    @Override
    public VertexConsumer vertex(double x, double y, double z) {
        delegate.vertex(x, y, z);
        return this;
    }

    @Override
    public VertexConsumer color(int red, int green, int blue, int alpha) {
        delegate.color(red * r / 255, green * g / 255, blue * b / 255, alpha);
        return this;
    }

    @Override
    public VertexConsumer texture(float u, float v) {
        delegate.texture(u, v);
        return this;
    }

    @Override
    public VertexConsumer overlay(int u, int v) {
        delegate.overlay(u, v);
        return this;
    }

    @Override
    public VertexConsumer light(int u, int v) {
        delegate.light(u, v);
        return this;
    }

    @Override
    public VertexConsumer normal(float x, float y, float z) {
        delegate.normal(x, y, z);
        return this;
    }
}
