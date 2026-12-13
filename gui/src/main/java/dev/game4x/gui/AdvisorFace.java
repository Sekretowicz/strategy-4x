package dev.game4x.gui;

/** Голова советника справа вверху с выражением лица и рамка с его репликой. */
public final class AdvisorFace extends Widget {
    private final int advisor;
    private final int mood;
    private final int era;
    private final String remark;
    private final Rect speech;

    public AdvisorFace(int advisor, int mood, int era, String remark, Rect speech) {
        this.advisor = advisor;
        this.mood = mood;
        this.era = era;
        this.remark = remark;
        this.speech = speech;
    }

    public int advisor() {
        return advisor;
    }

    /** Столбец листа: 0 доволен, 2 грустен, 3 удивлён. */
    public int mood() {
        return mood;
    }

    public int era() {
        return era;
    }

    public String remark() {
        return remark;
    }

    public Rect speech() {
        return speech;
    }

    @Override
    protected void paint(Render render) {
        render.paint(this);
    }
}
