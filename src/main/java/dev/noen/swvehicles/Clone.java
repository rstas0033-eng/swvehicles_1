package dev.noen.swvehicles;

/** Персонажи: здоровье, урон выстрела, пауза между выстрелами в тиках, цвет яйца призыва. */
public enum Clone {
    YVAN("yvan", 46, 5f, 5, 0x8a4a22),
    AHSUR("ahsur", 40, 5f, 4, 0x5a5f70),
    PYRON("pyron", 50, 6f, 7, 0x2e3038),
    DEVRIS("devris", 40, 5.5f, 5, 0x9a9a9a);

    public final String id;
    public final int health, fireDelay, color;
    public final float damage;

    Clone(String id, int health, float damage, int fireDelay, int color) {
        this.id = id; this.health = health; this.damage = damage; this.fireDelay = fireDelay; this.color = color;
    }
}
