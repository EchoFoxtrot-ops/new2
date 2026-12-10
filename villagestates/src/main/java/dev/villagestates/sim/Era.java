package dev.villagestates.sim;

public enum Era {
    WOOD("Деревянная эпоха", 1, 1.0),
    IRON("Железная эпоха", 10, 1.5),
    MEDIEVAL("Средневековье", 20, 2.0),
    INDUSTRIAL("Индустриальная эпоха", 35, 2.5),
    FIREARMS("Эпоха огнестрела", 50, 4.0);

    public final String title;
    public final int startDay;
    public final double power;

    Era(String title, int startDay, double power) {
        this.title = title;
        this.startDay = startDay;
        this.power = power;
    }

    public static Era forDay(int day) {
        Era result = WOOD;
        for (Era era : values()) {
            if (day >= era.startDay) result = era;
        }
        return result;
    }
}
