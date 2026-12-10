package dev.villagestates.sim;

public enum Culture {
    NORTH("Северяне", new String[]{"Хольмгард", "Ледяной Брод", "Вьюжный", "Ярлсхейм", "Соколий Утёс", "Морозное"}),
    DESERT("Пустынники", new String[]{"Аль-Сахра", "Медный Оазис", "Барханск", "Сухой Колодец", "Солнцеград", "Каср"}),
    FOREST("Лесные", new String[]{"Дубрава", "Зелёный Лог", "Медвежий Угол", "Липки", "Ольховка", "Родники"});

    public final String title;
    private final String[] names;

    Culture(String title, String[] names) {
        this.title = title;
        this.names = names;
    }

    /** Свободное название; если все заняты, добавляется номер. */
    public String pickName(java.util.Random random, java.util.Set<String> taken) {
        int start = random.nextInt(names.length);
        for (int round = 1; ; round++) {
            for (int i = 0; i < names.length; i++) {
                String name = names[(start + i) % names.length] + (round == 1 ? "" : " " + round);
                if (!taken.contains(name)) return name;
            }
        }
    }
}
