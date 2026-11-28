package com.warmod.dynmap;

import com.warmod.domain.ChunkKey;
import com.warmod.domain.ChunkSets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ChunkOutliner {
   private ChunkOutliner() {
   }

   public static List<ChunkOutliner.Outline> outline(Set<Long> chunks) {
      List<ChunkOutliner.Outline> result = new ArrayList<>();

      for (Set<Long> component : ChunkSets.components(chunks)) {
         result.addAll(traceOuterLoops(component));
      }

      return result;
   }

   private static List<ChunkOutliner.Outline> traceOuterLoops(Set<Long> component) {
      Map<Long, List<long[]>> edgesByStart = new HashMap<>();

      for (long key : component) {
         int x = ChunkKey.x(key);
         int z = ChunkKey.z(key);
         if (!component.contains(ChunkKey.pack(x, z - 1))) {
            addEdge(edgesByStart, x, z, x + 1, z);
         }

         if (!component.contains(ChunkKey.pack(x + 1, z))) {
            addEdge(edgesByStart, x + 1, z, x + 1, z + 1);
         }

         if (!component.contains(ChunkKey.pack(x, z + 1))) {
            addEdge(edgesByStart, x + 1, z + 1, x, z + 1);
         }

         if (!component.contains(ChunkKey.pack(x - 1, z))) {
            addEdge(edgesByStart, x, z + 1, x, z);
         }
      }

      List<ChunkOutliner.Outline> outers = new ArrayList<>();

      while (!edgesByStart.isEmpty()) {
         List<long[]> loop = chainLoop(edgesByStart);
         if (loop.size() >= 4) {
            ChunkOutliner.Outline outline = toOutline(loop);
            if (shoelace(outline) < 0.0) {
               outers.add(outline);
            }
         }
      }

      return outers;
   }

   private static void addEdge(Map<Long, List<long[]>> edges, int x1, int z1, int x2, int z2) {
      edges.computeIfAbsent(ChunkKey.pack(x1, z1), k -> new ArrayList<>()).add(new long[]{x1, z1, x2, z2});
   }

   private static List<long[]> chainLoop(Map<Long, List<long[]>> edgesByStart) {
      long startKey = edgesByStart.keySet().iterator().next();
      List<long[]> loop = new ArrayList<>();
      long current = startKey;
      long[] prev = null;

      do {
         List<long[]> outgoing = edgesByStart.get(current);
         if (outgoing == null || outgoing.isEmpty()) {
            break;
         }

         long[] edge = pickTurn(prev, outgoing);
         outgoing.remove(edge);
         if (outgoing.isEmpty()) {
            edgesByStart.remove(current);
         }

         loop.add(edge);
         prev = edge;
         current = ChunkKey.pack((int)edge[2], (int)edge[3]);
      } while (current != startKey);

      return current == startKey ? loop : List.of();
   }

   private static long[] pickTurn(long[] prev, List<long[]> outgoing) {
      if (prev != null && outgoing.size() != 1) {
         long dx1 = prev[2] - prev[0];
         long dz1 = prev[3] - prev[1];
         long[] best = outgoing.get(0);
         long bestCross = Long.MAX_VALUE;

         for (long[] e : outgoing) {
            long cross = dx1 * (e[3] - e[1]) - dz1 * (e[2] - e[0]);
            if (cross < bestCross) {
               bestCross = cross;
               best = e;
            }
         }

         return best;
      } else {
         return outgoing.get(outgoing.size() - 1);
      }
   }

   private static ChunkOutliner.Outline toOutline(List<long[]> loop) {
      List<long[]> points = new ArrayList<>();

      for (long[] edge : loop) {
         points.add(new long[]{edge[0], edge[1]});
      }

      List<long[]> kept = new ArrayList<>();
      int n = points.size();

      for (int i = 0; i < n; i++) {
         long[] prev = points.get((i - 1 + n) % n);
         long[] cur = points.get(i);
         long[] next = points.get((i + 1) % n);
         boolean collinear = prev[0] == cur[0] && cur[0] == next[0] || prev[1] == cur[1] && cur[1] == next[1];
         if (!collinear) {
            kept.add(cur);
         }
      }

      double[] xs = new double[kept.size()];
      double[] zs = new double[kept.size()];

      for (int ix = 0; ix < kept.size(); ix++) {
         xs[ix] = kept.get(ix)[0] * 16.0;
         zs[ix] = kept.get(ix)[1] * 16.0;
      }

      return new ChunkOutliner.Outline(xs, zs);
   }

   private static double shoelace(ChunkOutliner.Outline o) {
      double area = 0.0;
      int n = o.xs().length;
      int i = 0;

      for (int j = n - 1; i < n; j = i++) {
         area += (o.xs()[j] + o.xs()[i]) * (o.zs()[j] - o.zs()[i]);
      }

      return area / 2.0;
   }

   public record Outline(double[] xs, double[] zs) {
   }
}
