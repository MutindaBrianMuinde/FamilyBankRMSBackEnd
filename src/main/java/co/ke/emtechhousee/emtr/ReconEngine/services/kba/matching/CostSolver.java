package co.ke.emtechhousee.emtr.ReconEngine.services.kba.matching;

import java.util.Arrays;

public final class CostSolver {

    public static final double SENTINEL = 1_000_000.0;

    private CostSolver() {
    }

    public static int[] solve(double[][] cost) {
        int n = cost.length;
        if (n == 0) return new int[0];
        int m = cost[0].length;
        int size = Math.max(n, m);

        double[][] a = new double[size + 1][size + 1];
        for (int i = 1; i <= size; i++) {
            for (int j = 1; j <= size; j++) {
                a[i][j] = (i <= n && j <= m) ? cost[i - 1][j - 1] : SENTINEL;
            }
        }

        double[] u = new double[size + 1];
        double[] v = new double[size + 1];
        int[] p = new int[size + 1];
        int[] way = new int[size + 1];

        for (int i = 1; i <= size; i++) {
            p[0] = i;
            int j0 = 0;
            double[] minv = new double[size + 1];
            boolean[] used = new boolean[size + 1];
            Arrays.fill(minv, Double.MAX_VALUE / 2);

            do {
                used[j0] = true;
                int i0 = p[j0];
                int j1 = -1;
                double delta = Double.MAX_VALUE / 2;

                for (int j = 1; j <= size; j++) {
                    if (!used[j]) {
                        double cur = a[i0][j] - u[i0] - v[j];
                        if (cur < minv[j]) {
                            minv[j] = cur;
                            way[j] = j0;
                        }
                        if (minv[j] < delta) {
                            delta = minv[j];
                            j1 = j;
                        }
                    }
                }
                for (int j = 0; j <= size; j++) {
                    if (used[j]) {
                        u[p[j]] += delta;
                        v[j] -= delta;
                    } else {
                        minv[j] -= delta;
                    }
                }
                j0 = j1;
            } while (p[j0] != 0);

            do {
                int j1 = way[j0];
                p[j0] = p[j1];
                j0 = j1;
            } while (j0 != 0);
        }

        int[] result = new int[n];
        Arrays.fill(result, -1);
        for (int j = 1; j <= size; j++) {
            if (p[j] != 0 && p[j] <= n && j <= m) {
                result[p[j] - 1] = j - 1;
            }
        }
        return result;
    }
}