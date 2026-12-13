package dev.game4x.core.world;

/**
 * Торговая сеть: что дошло до каждого города — число источников ресурса на пару (город, ресурс), виды роскоши и номер сети.
 * Считают правила ({@code TradeRules}), здесь это только хранится; устаревает, когда меняются границы, города, колонии или
 * сделки ({@link #markStale}). Выделено из {@link World}: мир держит состояние полем {@code trade()}.
 */
public final class TradeState {
    private byte[] cityResources = new byte[0];
    private short[] cityLuxuries = new short[16];
    /** Торговая сеть города по последнему пересчёту: номер города, с которого начался её разлив. */
    private int[] cityNetworks = new int[0];
    private boolean stale = true;
    private final int resourceKinds;

    TradeState(int resourceKinds) {
        this.resourceKinds = resourceKinds;
    }

    /** Сеть устарела: пора пересчитать, что до каких городов дошло. */
    void markStale() {
        stale = true;
    }

    /** Пора ли пересчитать, что до каких городов дошло. */
    public boolean stale() {
        return stale;
    }

    /**
     * Записывает пересчитанную торговую сеть.
     *
     * @param resources источников ресурса в сети города: {@code [city * число видов ресурсов + ресурс]}; с учётом обмена
     *                  между игроками может быть меньше нуля
     * @param luxuries  сколько видов роскоши дошло до каждого города
     * @param networks  сеть каждого города: номер города, с которого начался её разлив
     */
    public void set(byte[] resources, short[] luxuries, int[] networks) {
        cityResources = resources;
        cityLuxuries = luxuries;
        cityNetworks = networks;
        stale = false;
    }

    /** Дошёл ли ресурс до города, по последнему пересчёту. */
    public boolean cityResource(int city, int resource) {
        return cityResources[city * resourceKinds + resource] > 0;
    }

    /** Сколько источников ресурса в торговой сети города, по последнему пересчёту. */
    public int cityResourceCount(int city, int resource) {
        return Math.max(0, cityResources[city * resourceKinds + resource]);
    }

    /** То же с учётом обмена без нижней границы: свои источники плюс полученные минус отданные. */
    public int cityResourceBalance(int city, int resource) {
        return cityResources[city * resourceKinds + resource];
    }

    /** Торговая сеть города, по последнему пересчёту: у городов одной сети номер один. */
    public int cityNetwork(int city) {
        return cityNetworks[city];
    }

    /** Сколько видов роскоши дошло до города, по последнему пересчёту. */
    public int cityLuxuries(int city) {
        return cityLuxuries[city];
    }

    // ---- Отпечаток мира

    long mixLuxuries(long hash, int city) {
        return World.mix(hash, cityLuxuries.length > city ? cityLuxuries[city] : 0);
    }

    long mixResources(long hash, int cities) {
        int count = Math.min(cityResources.length, cities * resourceKinds);
        for (int i = 0; i < count; i++) {
            hash = World.mix(hash, cityResources[i]);
        }
        return hash;
    }

    long mixStale(long hash) {
        return World.mix(hash, stale ? 1 : 0);
    }
}
