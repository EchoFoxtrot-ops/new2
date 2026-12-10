package dev.villagestates.sim;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.Random;
import java.util.Set;

/** Всё состояние симуляции. Ничего не знает о Minecraft. */
public final class World {
    /** Деревни ближе этого расстояния (в блоках) считаются одной. */
    public static final int MIN_DISTANCE = 160;

    public int day = 1;
    public final List<Settlement> settlements = new ArrayList<>();
    /** Ключ: два государства через SEPARATOR. */
    public final Map<String, Relation> relations = new TreeMap<>();
    /** Ключ: UUID игрока строкой. */
    public final Map<String, PlayerRecord> players = new TreeMap<>();
    /** Государства под защитой после основания игроком: название -> до какого дня. */
    public final Map<String, Integer> protectedUntil = new TreeMap<>();

    public static final String SEPARATOR = "\u0001";
    private static final int NEIGHBOUR_DISTANCE = 1200;

    public Era era() {
        return Era.forDay(day);
    }

    public Settlement near(int x, int z) {
        for (Settlement s : settlements) {
            long dx = s.x - x, dz = s.z - z;
            if (dx * dx + dz * dz < (long) MIN_DISTANCE * MIN_DISTANCE) return s;
        }
        return null;
    }

    public Settlement ownerOfChunk(int chunkX, int chunkZ) {
        for (Settlement s : settlements) {
            if (s.ownsChunk(chunkX, chunkZ)) return s;
        }
        return null;
    }

    public Settlement found(Culture culture, int x, int z, Random random) {
        Set<String> taken = new HashSet<>();
        for (Settlement s : settlements) { taken.add(s.name); taken.add(s.realm); }
        Settlement s = new Settlement(culture.pickName(random, taken), culture, x, z);
        settlements.add(s);
        return s;
    }

    /** Прожить один день. Возвращает новости для игроков. */
    public List<String> advanceDay(Random random) {
        List<String> news = new ArrayList<>();
        Era before = era();
        day++;
        if (era() != before) news.add("Наступила новая эра: " + era().title + "!");
        for (Settlement s : settlements) live(s, random, news);
        diplomacy(random, news);
        cleanup(news);
        return news;
    }

    private void live(Settlement s, Random random, List<String> news) {
        Government g = s.government;
        double eraBonus = 1 + era().ordinal() * 0.12;

        // Земли не бесконечны: чем больше людей, тем меньше отдача от каждого.
        double workers = Math.min(s.population, 60) + Math.max(0, s.population - 60) * 0.4;
        s.food += workers * 1.15 * g.food * eraBonus - s.population;
        s.wood += s.population * 0.30 * g.resources;
        if (era().ordinal() >= Era.IRON.ordinal()) s.iron += s.population * 0.08 * g.resources;

        double roll = random.nextDouble();
        if (roll < 0.04) {
            s.food -= s.population * 4;
            s.stability -= 12;
            news.add(s.name + ": неурожай! Народ недоволен.");
        } else if (roll < 0.07) {
            s.food += s.population * 2;
            s.stability += 8;
        }

        boolean hungry = s.food < 0;
        if (hungry) {
            s.food = 0;
            s.population = Math.max(4, s.population - 1 - s.population / 20);
            s.stability -= 10;
        }
        s.food = Math.min(s.food, s.population * 10);

        int capacity = 40 + era().ordinal() * 30;
        if (!hungry && s.food > s.population * 2 && s.population < capacity && s.wood >= 5
                && random.nextDouble() < 0.6 * g.growth) {
            int born = 1 + s.population / 30;
            s.population = Math.min(capacity, s.population + born);
            s.wood -= 5;
        }

        // Спокойствие тянется к норме строя; теснота его снижает.
        double target = g.baseStability - Math.max(0, s.population - 50) * 0.25;
        s.stability += (target - s.stability) * 0.08 + random.nextDouble() * 10 - 5;
        s.stability = Math.max(0, Math.min(100, s.stability));

        if (g == Government.COMMUNE && s.population >= 20) {
            s.government = otherGovernment(g, random);
            news.add(s.name + " выбирает путь: " + s.government.title + ".");
        }

        if (s.stability < 40 && s.population >= 12 && random.nextDouble() < 0.20) rebel(s, random, news);
    }

    public void rebel(Settlement s, Random random, List<String> news) {
        s.government = otherGovernment(s.government, random);
        if (!s.realm.equals(s.name) && realmSize(s.name) == 0) {
            news.add(s.name + " сбрасывает власть государства " + s.realm + " и снова свободно.");
            s.realm = s.name;
        }
        s.population = Math.max(4, s.population - Math.max(2, s.population / 8));
        s.food *= 0.6;
        s.stability = 60;
        s.rebellions++;
        news.add("ВОССТАНИЕ в " + s.name + "! Новая власть: " + s.government.title + ".");
    }

    private static Government otherGovernment(Government current, Random random) {
        List<Government> options = new ArrayList<>(List.of(
                Government.DEMOCRACY, Government.COMMUNISM, Government.TOTALITARIAN));
        options.remove(current);
        return options.get(random.nextInt(options.size()));
    }

    // ---------- государства, дипломатия и войны ----------

    public static String key(String a, String b) {
        return a.compareTo(b) < 0 ? a + SEPARATOR + b : b + SEPARATOR + a;
    }

    public Relation relation(String a, String b) {
        return relations.computeIfAbsent(key(a, b), k -> new Relation());
    }

    public boolean atWar(String a, String b) {
        if (a.isEmpty() || b.isEmpty() || a.equals(b)) return false;
        Relation r = relations.get(key(a, b));
        return r != null && r.war;
    }

    public int realmSize(String realm) {
        int count = 0;
        for (Settlement s : settlements) if (s.realm.equals(realm)) count++;
        return count;
    }

    public Settlement byName(String name) {
        for (Settlement s : settlements) if (s.name.equals(name)) return s;
        return null;
    }

    public boolean ruledByPlayer(String realm) {
        for (PlayerRecord p : players.values()) if (p.ruler && p.realm.equals(realm)) return true;
        return false;
    }

    public void declareWar(String a, String b, List<String> news) {
        if (a.equals(b)) return;
        Relation r = relation(a, b);
        if (r.war) return;
        r.war = true;
        r.alliance = false;
        r.since = day;
        r.score = Math.min(r.score, -60);
        news.add("ВОЙНА: " + a + " против " + b + "!");
    }

    public void makePeace(String a, String b, List<String> news) {
        Relation r = relation(a, b);
        if (!r.war) return;
        r.war = false;
        r.score = -10;
        r.since = day;
        news.add("Мир: " + a + " и " + b + " прекращают войну.");
    }

    public void capture(Settlement target, String newRealm, List<String> news) {
        String old = target.realm;
        if (old.equals(newRealm)) return;
        for (Settlement s : settlements) {
            if (s.realm.equals(newRealm)) {
                target.government = s.government;
                break;
            }
        }
        target.realm = newRealm;
        target.stability = 45;
        target.garrisonDay = 0;
        target.population = Math.max(4, target.population - target.population / 10);
        news.add(newRealm + " захватывает " + target.name + " (раньше: " + old + ").");
    }

    private void diplomacy(Random random, List<String> news) {
        // Ближайшая пара поселений для каждой пары государств.
        Map<String, Settlement[]> borders = new TreeMap<>();
        for (int i = 0; i < settlements.size(); i++) {
            for (int j = i + 1; j < settlements.size(); j++) {
                Settlement a = settlements.get(i), b = settlements.get(j);
                if (a.realm.equals(b.realm) || a.distanceTo(b) > NEIGHBOUR_DISTANCE) continue;
                String k = key(a.realm, b.realm);
                Settlement[] best = borders.get(k);
                if (best == null || a.distanceTo(b) < best[0].distanceTo(best[1])) {
                    borders.put(k, new Settlement[]{a, b});
                }
            }
        }
        for (Settlement[] pair : borders.values()) {
            Settlement a = pair[0], b = pair[1];
            // Поселение могло только что сменить хозяина.
            if (a.realm.equals(b.realm)) continue;
            Relation r = relation(a.realm, b.realm);
            if (r.war) {
                if (day - r.since >= 10 && random.nextDouble() < 0.15
                        && !ruledByPlayer(a.realm) && !ruledByPlayer(b.realm)) {
                    makePeace(a.realm, b.realm, news);
                } else if (random.nextDouble() < 0.5) {
                    if (random.nextBoolean()) battle(a, b, random, news);
                    else battle(b, a, random, news);
                }
                continue;
            }
            int delta = random.nextInt(13) - 6;
            if (a.government == b.government && a.government != Government.COMMUNE) delta += 3;
            if (a.government == Government.TOTALITARIAN || b.government == Government.TOTALITARIAN) delta -= 4;
            if (a.distanceTo(b) < (a.radius() + b.radius() + 2) * 16) delta -= 3;
            r.score = Math.max(-100, Math.min(100, r.score + delta));
            if (!r.alliance && r.score >= 60) {
                r.alliance = true;
                news.add("Союз: " + a.realm + " и " + b.realm + ".");
            } else if (r.alliance && r.score < 30) {
                r.alliance = false;
                news.add("Союз распался: " + a.realm + " и " + b.realm + ".");
            }
            boolean protect = protectedUntil.getOrDefault(a.realm, 0) > day
                    || protectedUntil.getOrDefault(b.realm, 0) > day;
            if (!r.alliance && !protect && day >= 10 && r.score <= -30 && random.nextDouble() < 0.25) {
                declareWar(a.realm, b.realm, news);
            }
        }
    }

    private void battle(Settlement attacker, Settlement defender, Random random, List<String> news) {
        double attack = attacker.military(era()) * (0.6 + random.nextDouble() * 0.9);
        double defence = defender.military(era()) * (0.8 + random.nextDouble() * 0.9);
        attacker.population = Math.max(4, attacker.population - 1 - random.nextInt(3));
        defender.population = Math.max(4, defender.population - 1 - random.nextInt(3));
        defender.stability = Math.max(0, defender.stability - 4);
        if (attack > defence * 1.15 && random.nextDouble() < 0.4) {
            capture(defender, attacker.realm, news);
        } else {
            news.add("Бой у " + defender.name + ": войска " + attacker.realm + " отбиты.");
        }
    }

    /** Убирает отношения погибших государств и распускает игроков без страны. */
    public void cleanup(List<String> news) {
        relations.keySet().removeIf(k -> {
            String[] parts = k.split(SEPARATOR, 2);
            return realmSize(parts[0]) == 0 || realmSize(parts[1]) == 0;
        });
        for (PlayerRecord p : players.values()) {
            if (p.inRealm() && realmSize(p.realm) == 0) {
                news.add("Государство " + p.realm + " пало.");
                p.leave();
            }
        }
    }

    /** Ближайшее к точке поселение чужого государства (не союзного). */
    public Settlement nearestForeign(String realm, int x, int z) {
        Settlement best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Settlement s : settlements) {
            if (s.realm.equals(realm)) continue;
            Relation r = relations.get(key(realm, s.realm));
            if (r != null && r.alliance) continue;
            double d = Math.hypot(s.x - x, s.z - z);
            if (d < bestDistance) {
                best = s;
                bestDistance = d;
            }
        }
        return best;
    }

    /** Постоянный цвет государства в формате RGB. */
    public static int color(String realm) {
        int[] palette = {0xD94040, 0x3C7DD9, 0x3FAE52, 0xE0A526, 0x8E52C7, 0x2FB7B0,
                0xE06FA8, 0x8A5A32, 0xE8E8E8, 0x4A4A4A, 0x9BD13A, 0xF07830};
        return palette[Math.floorMod(realm.hashCode(), palette.length)];
    }
}
