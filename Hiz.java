import java.util.*;

public class Hiz {
    record Sarki(String ad, int sure) {}

    public static void main(String[] a) {
        int N = 1000000;
        Random rng = new Random(42);
        List<Sarki> l = new ArrayList<>(N);
        for (int i = 0; i < N; i++)
            l.add(new Sarki("Sarki " + rng.nextInt(1000000), rng.nextInt(300)));

        long t0 = System.nanoTime();
        l.sort(Comparator.comparing(Sarki::ad));
        long bulunan = 0;
        for (Sarki s : l) if (s.ad().contains("999")) bulunan++;
        long t1 = System.nanoTime();

        System.out.println("Java   : " + (t1 - t0) / 1_000_000 + " ms (bulunan: " + bulunan + ")");
    }
}
