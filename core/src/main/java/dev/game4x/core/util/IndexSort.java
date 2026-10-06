package dev.game4x.core.util;

/** Сортировка номеров по оценкам из отдельного массива, без упаковки в объекты. */
public final class IndexSort {

    private IndexSort() {
    }

    /**
     * Переставляет {@code items} по убыванию {@code score[item]}. Сортировка устойчивая: номера
     * с равной оценкой остаются в исходном порядке, поэтому на входе, упорядоченном по возрастанию,
     * равные идут по возрастанию номера.
     */
    public static void byScoreDescending(int[] items, double[] score) {
        int n = items.length;
        int[] from = items;
        int[] to = new int[n];
        for (int width = 1; width < n; width *= 2) {
            for (int start = 0; start < n; start += 2 * width) {
                int mid = Math.min(start + width, n);
                int end = Math.min(start + 2 * width, n);
                int left = start;
                int right = mid;
                for (int out = start; out < end; out++) {
                    if (left < mid && (right >= end || Double.compare(-score[from[left]], -score[from[right]]) <= 0)) {
                        to[out] = from[left++];
                    } else {
                        to[out] = from[right++];
                    }
                }
            }
            int[] swap = from;
            from = to;
            to = swap;
        }
        if (from != items) {
            System.arraycopy(from, 0, items, 0, n);
        }
    }
}
