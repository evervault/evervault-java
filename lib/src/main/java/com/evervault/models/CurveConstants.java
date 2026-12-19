package com.evervault.models;

/**
 * The parameters of a prime-field elliptic curve, as space-separated hex bytes, for the DER encoding of a public key
 * with explicit curve parameters.
 */
public class CurveConstants {
    public final String p;
    public final String a;
    public final String b;
    public final String seed;
    public final String generator;
    public final String n;
    public final String h;

    protected CurveConstants(String p, String a, String b, String seed, String generator, String n, String h) {
        this.p = p;
        this.a = a;
        this.b = b;
        this.seed = seed;
        this.generator = generator;
        this.n = n;
        this.h = h;
    }
}
