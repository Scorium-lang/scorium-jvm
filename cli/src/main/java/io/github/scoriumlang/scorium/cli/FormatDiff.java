package io.github.scoriumlang.scorium.cli;

import java.io.PrintStream;

/**
 * A minimal LCS-based line diff, printed like a compact unified diff. Good enough for a config
 * file's typical formatter changes (spacing, comment normalization) without pulling in a diff
 * dependency for one CLI flag. Ported from scorium-go's {@code printFormatDiff}.
 */
final class FormatDiff {

  private FormatDiff() {}

  static void print(PrintStream out, PrintStream err, String original, String formatted) {
    String[] a = original.split("\n", -1);
    String[] b = formatted.split("\n", -1);
    int n = a.length;
    int m = b.length;
    if ((long) n * m > 4_000_000L) {
      err.print("(diff omitted: file too large)" + "\n");
      return;
    }
    int[][] lcs = new int[n + 1][m + 1];
    for (int i = n - 1; i >= 0; i--) {
      for (int j = m - 1; j >= 0; j--) {
        if (a[i].equals(b[j])) {
          lcs[i][j] = lcs[i + 1][j + 1] + 1;
        } else {
          lcs[i][j] = Math.max(lcs[i + 1][j], lcs[i][j + 1]);
        }
      }
    }
    int i = 0;
    int j = 0;
    while (i < n && j < m) {
      if (a[i].equals(b[j])) {
        i++;
        j++;
      } else if (lcs[i + 1][j] >= lcs[i][j + 1]) {
        out.print("- " + a[i] + "\n");
        i++;
      } else {
        out.print("+ " + b[j] + "\n");
        j++;
      }
    }
    for (; i < n; i++) {
      out.print("- " + a[i] + "\n");
    }
    for (; j < m; j++) {
      out.print("+ " + b[j] + "\n");
    }
  }
}
