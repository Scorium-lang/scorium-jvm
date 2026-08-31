package io.github.scoriumlang.scorium.schema;

import java.util.Collection;

/** Nearest-name suggestion for an unknown key/node, via Levenshtein distance. */
final class Suggest {

  private Suggest() {}

  /**
   * The closest candidate to {@code name} within edit distance 2 (exclusive of an exact match), or
   * {@code null} if none qualifies.
   */
  static String nearest(String name, Collection<String> candidates) {
    String best = null;
    int bestDistance = Integer.MAX_VALUE;
    for (String candidate : candidates) {
      int distance = levenshtein(name, candidate);
      int maxLen = Math.max(name.length(), candidate.length());
      if (distance == 0 || distance > 2 || distance >= maxLen) {
        continue;
      }
      if (distance < bestDistance) {
        best = candidate;
        bestDistance = distance;
      }
    }
    return best;
  }

  private static int levenshtein(String left, String right) {
    int[] row = new int[right.length() + 1];
    for (int j = 0; j < row.length; j++) {
      row[j] = j;
    }
    for (int i = 1; i <= left.length(); i++) {
      int previousDiagonal = row[0];
      row[0] = i;
      for (int j = 1; j <= right.length(); j++) {
        int previous = row[j];
        int cost = left.charAt(i - 1) == right.charAt(j - 1) ? 0 : 1;
        int min = Math.min(row[j] + 1, row[j - 1] + 1);
        min = Math.min(min, previousDiagonal + cost);
        row[j] = min;
        previousDiagonal = previous;
      }
    }
    return row[right.length()];
  }
}
