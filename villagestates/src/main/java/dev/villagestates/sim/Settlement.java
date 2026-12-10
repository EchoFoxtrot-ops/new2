package dev.villagestates.sim;

/** Деревня как набор чисел: живёт, даже когда чанки не загружены. */
public final class Settlement {
    public String name;
    /** Государство, которому принадлежит поселение. Сначала совпадает с названием. */
    public String realm;
    public Culture culture;
    public Government government = Government.COMMUNE;
    public int x;
    public int z;
    public int population = 8;
    public double food = 40;
    public double wood = 20;
    public double iron = 0;
    public double stability = 65;
    public int rebellions = 0;
    /** Сколько эпох уже получили свои постройки. */
    public int built = 0;
    /** День, в который последний раз выставляли гарнизон. */
    public int garrisonDay = 0;

    public Settlement(String name, Culture culture, int x, int z) {
        this.name = name;
        this.realm = name;
        this.culture = culture;
        this.x = x;
        this.z = z;
    }

    /** Радиус территории в чанках. */
    public int radius() {
        return Math.min(8, 1 + population / 15);
    }

    public boolean ownsChunk(int chunkX, int chunkZ) {
        return Math.abs(chunkX - (x >> 4)) <= radius() && Math.abs(chunkZ - (z >> 4)) <= radius();
    }

    public int military(Era era) {
        return (int) Math.round(population * 0.25 * era.power * government.army);
    }

    public double distanceTo(Settlement other) {
        return Math.hypot(x - other.x, z - other.z);
    }
}
