package com.example.shuffler;

public class TextShuffler {

    // 硬编码种子（改这里就能换打乱效果，但要保证打乱/还原用同一值）
    private static final int FIXED_SEED = 12345;

    // 标点集合：这些字符位置固定不动（含空格和单引号）
    private static final String PUNCT =
            "，。！？；：、…—·（）【】《》「」『』〔〕,.!?;:()[]{}<>-_/|&@#%^*=+`~ '";

    public static String shuffle(String input) {
        return transform(input, true);
    }

    public static String unshuffle(String input) {
        return transform(input, false);
    }

    private static String transform(String input, boolean isShuffle) {
        if (input == null || input.isEmpty()) return "";

        int[] cps = splitCodePoints(input);
        int n = cps.length;

        // 分类：文字 / 标点
        int[] letters = new int[n];
        boolean[] isLetter = new boolean[n];
        int m = 0;
        for (int i = 0; i < n; i++) {
            if (!isPunct(cps[i])) {
                isLetter[i] = true;
                letters[m++] = cps[i];
            }
        }
        if (m < 2) return input;

        // 用同一个种子生成 J 序列（确定性）
        int[] J = new int[m]; // J[1..m-1]，J[0] 不使用
        int seed = FIXED_SEED;
        for (int i = 1; i < m; i++) {
            seed = (seed * 25173 + 13849) % 65536;
            J[i] = seed % (i + 1);
        }

        // 对称操作：
        //   shuffle 用 i 从 m-1 降到 1 swap
        //   unshuffle 用 i 从 1 升到 m-1 swap
        if (isShuffle) {
            for (int i = m - 1; i >= 1; i--) {
                int j = J[i];
                int tmp = letters[i];
                letters[i] = letters[j];
                letters[j] = tmp;
            }
        } else {
            for (int i = 1; i < m; i++) {
                int j = J[i];
                int tmp = letters[i];
                letters[i] = letters[j];
                letters[j] = tmp;
            }
        }

        // 按原位置回填：标点原样留在原位，文字依次填入空位
        StringBuilder sb = new StringBuilder();
        int li = 0;
        for (int i = 0; i < n; i++) {
            if (isLetter[i]) sb.appendCodePoint(letters[li++]);
            else            sb.appendCodePoint(cps[i]);
        }
        return sb.toString();
    }

    private static boolean isPunct(int cp) {
        if (cp > 0xFFFF) return false;          // 超出 BMP 的一律当文字
        return PUNCT.indexOf((char) cp) >= 0;
    }

    private static int[] splitCodePoints(String s) {
        int count = s.codePointCount(0, s.length());
        int[] cps = new int[count];
        int idx = 0, i = 0, len = s.length();
        while (i < len) {
            int cp = s.codePointAt(i);
            cps[idx++] = cp;
            i += Character.charCount(cp);
        }
        return cps;
    }
}