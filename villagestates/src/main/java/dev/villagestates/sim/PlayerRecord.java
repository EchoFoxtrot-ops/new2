package dev.villagestates.sim;

public final class PlayerRecord {
    public enum Quest { NONE, CAPTURE, KILL }

    public static final int KILL_GOAL = 5;

    public String realm = "";
    public boolean ruler = false;
    public int merit = 0;
    public Quest quest = Quest.NONE;
    /** Название поселения (CAPTURE) или государства (KILL). */
    public String target = "";
    public int progress = 0;

    public boolean inRealm() {
        return !realm.isEmpty();
    }

    public String rank() {
        if (!inRealm()) return "Странник";
        if (ruler) return "Правитель";
        if (merit >= 700) return "Генерал";
        if (merit >= 350) return "Капитан";
        if (merit >= 150) return "Сержант";
        if (merit >= 50) return "Солдат";
        return "Рекрут";
    }

    /** Сколько бойцов можно держать при себе. */
    public int armyLimit() {
        if (!inRealm()) return 0;
        if (ruler || merit >= 700) return 32;
        if (merit >= 350) return 16;
        if (merit >= 150) return 8;
        if (merit >= 50) return 4;
        return 0;
    }

    public void clearQuest() {
        quest = Quest.NONE;
        target = "";
        progress = 0;
    }

    public void leave() {
        realm = "";
        ruler = false;
        merit = 0;
        clearQuest();
    }
}
