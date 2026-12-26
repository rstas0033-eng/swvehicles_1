package dev.noen.swvehicles;

/** Все настройки техники. Координаты сидений и стволов заданы в пикселях модели (нос = -Z). */
public enum Kind {
    //      id          режим         скорость hp  масштаб ширина высота центрZ камера взрыв
    ARC170("arc170", Mode.FLYER, 1.3f, 120, 0.9f, 6f, 3.5f, 26f, 12f, false,
            seats(0,32,-4,  0,44,30,  0,45,76), seats(-176,17,-55,  176,17,-55)),
    ATRT("atrt", Mode.WALKER, 0.28f, 60, 0.7f, 1.6f, 3.0f, -12f, 2f, false,
            seats(0,46,-4), seats(1,37,-41)),
    BARC("barc", Mode.HOVER, 0.9f, 40, 0.7f, 1.8f, 1.4f, -19f, 2f, false,
            seats(0,17,2), seats(-14,23,0,  14,23,0)),
    ETA2("eta2", Mode.FLYER, 1.6f, 80, 0.7f, 4f, 2.0f, -29f, 6f, false,
            seats(0,13,-2), seats(-15,16,-94,  15,16,-94)),
    JUGGERNAUT("juggernaut", Mode.GROUND, 0.45f, 500, 1.0f, 8f, 8f, 13f, 20f, true,
            seats(0,93,-131,  -15,66,-60,  15,66,-60,  -15,66,0,  15,66,0,  -15,66,60,  15,66,60,  0,66,100),
            seats(0,128,-135)),
    LAAT("laat", Mode.FLYER, 0.9f, 250, 1.0f, 8f, 6f, 35f, 18f, true,
            seats(0,48,-84,  0,64,-50,  -10,14,10,  10,14,10,  -10,14,40,  10,14,40,  -10,14,70,  10,14,70),
            seats(-25,113,-16,  25,113,-16,  0,20,-125)),
    GUNSHIP("gunship", Mode.FLYER, 1.0f, 150, 0.8f, 4f, 3.5f, 55f, 9f, false,
            seats(-9,40,3,  9,40,3), seats(-25,55,-18,  25,55,-18)),
    TX130("tx130", Mode.HOVER, 0.7f, 200, 0.9f, 5f, 3.0f, -16f, 8f, true,
            seats(0,26,-6,  0,50,39), seats(-38,40,-62,  38,40,-62)),
    YWING("ywing", Mode.FLYER, 1.2f, 180, 0.8f, 5f, 3.5f, 130f, 16f, true,
            seats(0,49,1,  0,52,33), seats(-10,44,-106,  10,44,-106));

    public enum Mode { GROUND, WALKER, HOVER, FLYER }

    /** Истребители: пушки стреляют по очереди, прицел ограничен конусом перед носом. */
    public boolean fighter() { return this == ARC170 || this == ETA2 || this == YWING || this == GUNSHIP; }

    public final String id;
    public final Mode mode;
    public final float speed, scale, width, height, centerZ, camera;
    public final int health;
    public final boolean explosive;
    public final float[][] seats, muzzles;

    Kind(String id, Mode mode, float speed, int health, float scale, float width, float height,
         float centerZ, float camera, boolean explosive, float[][] seats, float[][] muzzles) {
        this.id = id; this.mode = mode; this.speed = speed; this.health = health; this.scale = scale;
        this.width = width; this.height = height; this.centerZ = centerZ; this.camera = camera;
        this.explosive = explosive; this.seats = seats; this.muzzles = muzzles;
    }

    private static float[][] seats(float... v) {
        float[][] out = new float[v.length / 3][3];
        for (int i = 0; i < v.length; i++) out[i / 3][i % 3] = v[i];
        return out;
    }
}
