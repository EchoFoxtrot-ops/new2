package dev.villagestates.sim;

public enum Government {
    //        название        еда   ресурсы рост  армия  спокойствие
    COMMUNE("Община",         1.00, 1.00,   1.00, 1.00,  65),
    DEMOCRACY("Демократия",   1.10, 1.00,   1.20, 0.80,  72),
    COMMUNISM("Коммунизм",    0.95, 1.35,   1.00, 1.10,  55),
    TOTALITARIAN("Тоталитаризм", 1.00, 1.15, 0.85, 1.60, 42);

    public final String title;
    public final double food;
    public final double resources;
    public final double growth;
    public final double army;
    public final int baseStability;

    Government(String title, double food, double resources, double growth, double army, int baseStability) {
        this.title = title;
        this.food = food;
        this.resources = resources;
        this.growth = growth;
        this.army = army;
        this.baseStability = baseStability;
    }
}
