import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Dibuja los 12 fondos del calendario (uno por mes) y arma el resource pack NightCalendar-pack.zip.
 *
 * Uso (desde la carpeta NightCalendar):  java pack-tools/GenPack.java
 *
 * Para cambiar un mes con tu propio dibujo: guarda un PNG de 704 de ancho y 500 de alto como
 *     pack/paint/mes-01.png (enero) ... pack/paint/mes-12.png (diciembre)
 * y vuelve a ejecutar. Los meses sin archivo usan el dibujo de aquí.
 * En pack/paint/plantillas/ salen las plantillas de cada mes para pintar encima.
 *
 * Las casillas coinciden con CalendarMenu.java: si mueves botones allí, muévelos aquí.
 * Casilla (columna c, fila f): marco 18x18 en x=7+18c, y=17+18f.
 */
public final class GenPack {

    static final int W = 176;
    /** Alto de la parte del menú (cofre de 6 filas). Lo de abajo es el inventario normal de Minecraft. */
    static final int TOP = 125;
    static final int SCALE = 4;

    static final String[] NAMES = {"ENERO", "FEBRERO", "MARZO", "ABRIL", "MAYO", "JUNIO", "JULIO", "AGOSTO",
            "SEPTIEMBRE", "OCTUBRE", "NOVIEMBRE", "DICIEMBRE"};

    /** Un tema por mes: colores del fondo, adornos y título. */
    record Theme(int top, int bottom, int accent, int dim, int head1, int head2, int cell, int light,
                 int sa, int sb, int sc, int title, String[] sprite) {
    }

    static final Theme[] THEMES = {
            // 1 ENERO: año nuevo, fuegos artificiales
            new Theme(0x101a3a, 0x0a1026, 0xffd23c, 0x8a6a10, 0x2a3a7a, 0x18224a, 0x080d1e, 0x2a3a7a,
                    0xff5aa8, 0xffd23c, 0x5ad2ff, 0xffd23c,
                    new String[]{"a..a..a", ".a.b.a.", "..bbb..", "abbcbba", "..bbb..", ".a.b.a.", "a..a..a"}),
            // 2 FEBRERO: corazones
            new Theme(0x3a1030, 0x240a1e, 0xff6fa0, 0x8a2a50, 0x6a1f55, 0x3f1236, 0x1a0814, 0x6a1f55,
                    0xff4d7d, 0xffd0e0, 0xff9ac0, 0xff8fb8,
                    new String[]{".aa.aa.", "aaaaaaa", "aabaaaa", "aaaaaaa", ".aaaaa.", "..aaa..", "...a..."}),
            // 3 MARZO: primavera, tréboles
            new Theme(0x0f2e22, 0x0a1d16, 0x6fe36f, 0x2a7a3a, 0x1f6a3c, 0x124028, 0x06140e, 0x1f6a3c,
                    0x6fe36f, 0xffffff, 0xf2d03c, 0x8cff8c,
                    new String[]{".aa.aa.", "aaaaaaa", ".aaaaa.", "...b...", "...b...", "...b...", "...b..."}),
            // 4 ABRIL: lluvia
            new Theme(0x1d2c40, 0x121c2c, 0x6fb8ff, 0x2a5a8a, 0x2f4a70, 0x1c2e48, 0x0a121e, 0x2f4a70,
                    0x6fb8ff, 0xbfe3ff, 0xffffff, 0x9ad0ff,
                    new String[]{"...a...", "...a...", "..aaa..", ".aaaaa.", "aaabaaa", "aaaaaaa", ".aaaaa."}),
            // 5 MAYO: flores
            new Theme(0x1f2e2a, 0x12201c, 0xff8fd0, 0x8a3a6a, 0x3a5a4a, 0x223a2e, 0x0a1612, 0x3a5a4a,
                    0xff8fd0, 0xffe36f, 0x5acb6a, 0xffa8dc,
                    new String[]{"..a.a..", ".aaaaa.", "aabbbaa", ".aaaaa.", "..a.a..", "...c...", "..ccc.."}),
            // 6 JUNIO: otoño que empieza, hojas amarillo-verdosas
            new Theme(0x2a2e12, 0x1a1d0a, 0xc8d83c, 0x6a7a10, 0x6a7a22, 0x3f4a12, 0x0a1a2c, 0x8a9a32,
                    0xc8d83c, 0x7ab23a, 0xf2d03c, 0xe6f26a,
                    new String[]{"....aaa", "..aaaaa", ".aaaaaa", "aabaaa.", "abaaa..", "b.aa...", "b......"}),
            // 7 JULIO: hojas ámbar
            new Theme(0x3a2a10, 0x241808, 0xf2b134, 0x8a6010, 0x8a6218, 0x583c0c, 0x062228, 0xb88222,
                    0xf2b134, 0xc9781c, 0xffe08a, 0xffc94c,
                    new String[]{"...a...", "a.aaa.a", "aaaaaaa", ".aabaa.", "..aba..", "...b...", "...b..."}),
            // 8 AGOSTO: hojas rojo-naranja
            new Theme(0x3e1c10, 0x27100a, 0xe8642c, 0x8a3010, 0x8a3a1c, 0x58240e, 0x1c0c06, 0xb04a24,
                    0xe8642c, 0xb0301c, 0xf2a43c, 0xff8a4c,
                    new String[]{"..aaa..", ".aaaaa.", "aaaabaa", ".aaaba.", "aaabaa.", ".ab.a..", "b......"}),
            // 9 SEPTIEMBRE: hojas marrón y guinda, ya casi caídas
            new Theme(0x34200f, 0x20130a, 0xc0782c, 0x6a4010, 0x6a3a20, 0x43240f, 0x160d05, 0x8a5430,
                    0xb8501c, 0x7a2c14, 0xe0a040, 0xf0a860,
                    new String[]{".aaaaa.", "aaaaaaa", "aabaaaa", "aaabaaa", "aaaabaa", ".aaaaba.", "....b.."}),            // 10 OCTUBRE: Halloween, calabazas
            new Theme(0x1a0f26, 0x0d0716, 0xff7a1c, 0x8a3a0a, 0x4a2670, 0x2c1646, 0x08040e, 0x4a2670,
                    0xff7a1c, 0x3a2a10, 0x6aff3a, 0xff8a2c,
                    new String[]{"...c...", "..aaa..", ".aaaaa.", "aabaaba", "aaaaaaa", "abbbbba", ".aaaaa."}),
            // 11 NOVIEMBRE: velas
            new Theme(0x1c2630, 0x10161e, 0xffb02c, 0x7a5410, 0x3a4a5a, 0x222e3a, 0x070b10, 0x3a4a5a,
                    0xffb02c, 0xfff0c0, 0xe04a2c, 0xffc04c,
                    new String[]{"...a...", "...a...", "..bbb..", "..bbb..", "..bbb..", "..bbb..", "..bbb.."}),
            // 12 DICIEMBRE: Navidad, copos de nieve
            new Theme(0x1a2e22, 0x0f1d15, 0xff4444, 0x8a1a1a, 0x8a1e24, 0x521216, 0x08140c, 0x8a1e24,
                    0xffffff, 0xff4444, 0x5acb6a, 0xff6a6a,
                    new String[]{"...a...", "a..a..a", ".a.a.a.", "aaaaaaa", ".a.a.a.", "a..a..a", "...a..."}),
    };

    static final String[][] LETTERS = {
            {"A", ".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"},
            {"B", "####.", "#...#", "#...#", "####.", "#...#", "#...#", "####."},
            {"C", ".###.", "#...#", "#....", "#....", "#....", "#...#", ".###."},
            {"D", "####.", "#...#", "#...#", "#...#", "#...#", "#...#", "####."},
            {"E", "#####", "#....", "#....", "####.", "#....", "#....", "#####"},
            {"F", "#####", "#....", "#....", "####.", "#....", "#....", "#...."},
            {"G", ".###.", "#...#", "#....", "#.###", "#...#", "#...#", ".###."},
            {"I", "#####", "..#..", "..#..", "..#..", "..#..", "..#..", "#####"},
            {"J", "..###", "....#", "....#", "....#", "....#", "#...#", ".###."},
            {"L", "#....", "#....", "#....", "#....", "#....", "#....", "#####"},
            {"M", "#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#"},
            {"N", "#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#", "#...#"},
            {"O", ".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."},
            {"P", "####.", "#...#", "#...#", "####.", "#....", "#....", "#...."},
            {"R", "####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"},
            {"S", ".####", "#....", "#....", ".###.", "....#", "....#", "####."},
            {"T", "#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."},
            {"U", "#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."},
            {"V", "#...#", "#...#", "#...#", "#...#", "#...#", ".#.#.", "..#.."},
            {"Y", "#...#", "#...#", ".#.#.", "..#..", "..#..", "..#..", "..#.."},
            {"Z", "#####", "....#", "...#.", "..#..", ".#...", "#....", "#####"},
    };

    // ---------- utilidades de dibujo ----------

    static void px(BufferedImage img, int x, int y, int rgb) {
        if (x >= 0 && y >= 0 && x < img.getWidth() && y < img.getHeight()) {
            img.setRGB(x, y, 0xFF000000 | rgb);
        }
    }

    static void rect(BufferedImage img, int x, int y, int w, int h, int rgb) {
        for (int i = 0; i < w; i++) {
            for (int j = 0; j < h; j++) {
                px(img, x + i, y + j, rgb);
            }
        }
    }

    static int mix(int a, int b, double t) {
        Color ca = new Color(a), cb = new Color(b);
        return new Color((int) (ca.getRed() + (cb.getRed() - ca.getRed()) * t),
                (int) (ca.getGreen() + (cb.getGreen() - ca.getGreen()) * t),
                (int) (ca.getBlue() + (cb.getBlue() - ca.getBlue()) * t)).getRGB() & 0xFFFFFF;
    }

    static boolean used(int slot) {
        return (slot >= 9 && slot <= 44) || slot == 4 || slot == 45 || slot == 49 || slot == 53;
    }

    /**
     * Casilla hundida (efecto 3D): el fondo baja de oscuro a un poco más claro, el borde de arriba y de la
     * izquierda es casi negro (sombra) y el de abajo y la derecha brilla (luz).
     */
    static void cell(BufferedImage img, int x, int y, Theme t) {
        int shadow = mix(t.cell, 0x000000, 0.85);
        int glow = mix(t.light, 0xffffff, 0.35);
        rect(img, x, y, 18, 18, glow);
        rect(img, x, y, 17, 17, shadow);
        for (int j = 0; j < 16; j++) {
            rect(img, x + 1, y + 1 + j, 16, 1, mix(mix(t.head1, 0x000000, 0.25), mix(t.head1, 0xffffff, 0.12), j / 15.0));
        }
        // esquinas oscuras: dan sensación de profundidad
        px(img, x + 1, y + 1, shadow);
        px(img, x + 2, y + 1, mix(t.cell, 0x000000, 0.6));
        px(img, x + 1, y + 2, mix(t.cell, 0x000000, 0.6));
    }

    /** Casilla del premio del mes: igual de hundida pero con marco dorado que sobresale. */
    static void cellGold(BufferedImage img, int x, int y, Theme t) {
        int bright = mix(t.accent, 0xffffff, 0.55);
        rect(img, x - 2, y - 2, 22, 22, mix(t.dim, 0x000000, 0.5));
        rect(img, x - 1, y - 1, 20, 20, t.dim);
        rect(img, x - 1, y - 1, 19, 1, bright);
        rect(img, x - 1, y - 1, 1, 19, bright);
        rect(img, x, y, 18, 18, t.accent);
        cell(img, x, y, t);
        rect(img, x, y, 18, 1, t.accent);
        rect(img, x, y, 1, 18, t.accent);
        rect(img, x + 17, y, 1, 18, mix(t.accent, 0x000000, 0.3));
        rect(img, x, y + 17, 18, 1, mix(t.accent, 0x000000, 0.3));
    }

    /** Letras con grosor: varias copias hacia abajo-derecha forman el "lado" de la letra. */
    static void text(BufferedImage img, String word, int x, int y, int scale, int color, int shadow) {
        for (int pass = 0; pass < 4; pass++) {
            int cx = x;
            int depth = 2 - pass; // 2,1 = lado de la letra; 0 = cara; -1 = brillo de arriba
            for (char ch : word.toCharArray()) {
                for (String[] letter : LETTERS) {
                    if (letter[0].charAt(0) != ch) {
                        continue;
                    }
                    for (int row = 0; row < 7; row++) {
                        for (int col = 0; col < 5; col++) {
                            if (letter[row + 1].charAt(col) != '#') {
                                continue;
                            }
                            int c = depth > 0 ? mix(shadow, 0x000000, 0.15 * depth) : depth == 0 ? color : mix(color, 0xffffff, 0.55);
                            int dx = Math.max(depth, 0), dy = depth < 0 ? -1 : Math.max(depth, 0);
                            if (depth < 0) {
                                // el brillo solo en el borde de arriba de cada trazo
                                if (row == 0 || letter[row].charAt(col) != '#') {
                                    rect(img, cx + col * scale, y + row * scale - 0, scale, 1, c);
                                }
                            } else {
                                rect(img, cx + col * scale + dx, y + row * scale + dy, scale, scale, c);
                            }
                        }
                    }
                }
                cx += 6 * scale;
            }
        }
    }

    /** Dibujito con sombra (abajo-derecha) y un punto de luz, para que parezca que flota. */
    static void sprite(BufferedImage img, String[] rows, int x, int y, Theme t) {
        for (int pass = 0; pass < 2; pass++) {
            for (int r = 0; r < 7; r++) {
                for (int c = 0; c < 7; c++) {
                    char ch = rows[r].charAt(c);
                    int color = ch == 'a' ? t.sa : ch == 'b' ? t.sb : ch == 'c' ? t.sc : -1;
                    if (color < 0) {
                        continue;
                    }
                    if (pass == 0) {
                        px(img, x + c + 1, y + r + 1, mix(t.bottom, 0x000000, 0.75));
                    } else {
                        boolean top = r == 0 || rows[r - 1].charAt(c) == '.';
                        px(img, x + c, y + r, top ? mix(color, 0xffffff, 0.3) : color);
                    }
                }
            }
        }
    }

    /** Dibuja el menú de un mes (176x125 arriba a la izquierda de una imagen de 256x256). */
    static BufferedImage draw(int month, boolean preview) {
        return draw(month, preview, false);
    }

    /** pop = true: sin título ni adornos en la cabecera (esos salen afuera, en compose). */
    static BufferedImage draw(int month, boolean preview, boolean pop) {
        Theme t = THEMES[month - 1];
        BufferedImage img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
        boolean[][] busy = new boolean[W][TOP];

        // Fondo con degradado
        for (int y = 0; y < TOP; y++) {
            rect(img, 0, y, W, 1, mix(t.top, t.bottom, y / (double) TOP));
        }
        // Lugares ocupados: marco, cabecera y casillas
        for (int x = 0; x < W; x++) {
            for (int y = 0; y < TOP; y++) {
                busy[x][y] = x < 4 || x >= W - 4 || y < 18 || y >= TOP - 1;
            }
        }
        for (int s = 0; s < 54; s++) {
            if (!used(s)) {
                continue;
            }
            int x0 = 6 + 18 * (s % 9), y0 = 16 + 18 * (s / 9);
            for (int x = x0; x < x0 + 20; x++) {
                for (int y = y0; y < y0 + 20; y++) {
                    if (x >= 0 && x < W && y >= 0 && y < TOP) {
                        busy[x][y] = true;
                    }
                }
            }
        }
        Random random = new Random(1000L + month);
        // Estrellitas / puntitos
        for (int i = 0; i < 90; i++) {
            int x = random.nextInt(W), y = random.nextInt(TOP);
            if (!busy[x][y]) {
                px(img, x, y, random.nextInt(4) == 0 ? mix(t.accent, 0xffffff, 0.5) : mix(t.top, t.accent, 0.35));
            }
        }
        // Dibujitos del mes por los huecos
        int placed = 0;
        for (int tries = 0; tries < 600 && placed < (month >= 6 && month <= 9 ? 20 : 12); tries++) {
            int x = 3 + random.nextInt(W - 10), y = 17 + random.nextInt(TOP - 24);
            boolean free = true;
            for (int i = -1; i < 8 && free; i++) {
                for (int j = -1; j < 8 && free; j++) {
                    int xx = x + i, yy = y + j;
                    free = xx >= 0 && yy >= 0 && xx < W && yy < TOP && !busy[xx][yy];
                }
            }
            if (!free) {
                continue;
            }
            sprite(img, t.sprite, x, y, t);
            for (int i = -2; i < 9; i++) {
                for (int j = -2; j < 9; j++) {
                    int xx = x + i, yy = y + j;
                    if (xx >= 0 && yy >= 0 && xx < W && yy < TOP) {
                        busy[xx][yy] = true;
                    }
                }
            }
            placed++;
        }

        // Luz desde arriba a la izquierda: esa zona del fondo se ve un poco más clara
        for (int x = 3; x < W - 3; x++) {
            for (int y = 17; y < TOP; y++) {
                if (!busy[x][y]) {
                    int c = img.getRGB(x, y) & 0xFFFFFF;
                    double light = 0.10 * Math.max(0, 1 - (x + (y - 17) * 1.6) / 190.0);
                    img.setRGB(x, y, 0xFF000000 | mix(c, 0xffffff, light));
                }
            }
        }
        // Sombras de las casillas sobre el fondo (abajo y a la derecha)
        for (int s = 0; s < 54; s++) {
            if (used(s)) {
                int x0 = 7 + 18 * (s % 9), y0 = 17 + 18 * (s / 9);
                for (int i = 0; i < 19; i++) {
                    for (int[] p : new int[][]{{x0 + 18, y0 + i}, {x0 + i, y0 + 18}}) {
                        if (p[0] < W - 3 && p[1] < TOP - 1 && (img.getRGB(p[0], p[1]) >>> 24) != 0) {
                            img.setRGB(p[0], p[1], 0xFF000000 | mix(img.getRGB(p[0], p[1]) & 0xFFFFFF, 0x000000, 0.45));
                        }
                    }
                }
            }
        }

        // Marco con relieve: luz arriba/izquierda, sombra abajo/derecha
        int dark = mix(t.bottom, 0x000000, 0.8);
        int bright = mix(t.accent, 0xffffff, 0.55);
        int shade = mix(t.accent, 0x000000, 0.5);
        rect(img, 0, 0, W, 1, dark);
        rect(img, 0, 0, 1, TOP, dark);
        rect(img, W - 1, 0, 1, TOP, dark);
        rect(img, 1, 1, W - 2, 1, bright);
        rect(img, 1, 1, 1, TOP, bright);
        rect(img, W - 2, 1, 1, TOP, shade);
        rect(img, 2, 2, W - 4, 1, t.accent);
        rect(img, 2, 2, 1, TOP, t.accent);
        rect(img, W - 3, 2, 1, TOP, mix(t.accent, 0x000000, 0.3));
        rect(img, 3, 17, W - 6, 1, mix(t.top, 0x000000, 0.5));
        rect(img, 3, 17, 1, TOP, mix(t.top, 0x000000, 0.45));
        rect(img, W - 4, 17, 1, TOP, mix(t.top, 0xffffff, 0.12));
        for (int[] c : new int[][]{{1, 1}, {W - 4, 1}}) {
            rect(img, c[0], c[1], 3, 3, t.sb);
            px(img, c[0], c[1], mix(t.sb, 0xffffff, 0.6));
        }

        // Cabecera: barra con brillo arriba y sombra abajo
        for (int y = 3; y < 16; y++) {
            int base = mix(t.head1, t.head2, (y - 3) / 12.0);
            rect(img, 3, y, W - 6, 1, y < 8 ? mix(base, 0xffffff, 0.14) : base);
        }
        rect(img, 3, 3, W - 6, 1, mix(t.head1, 0xffffff, 0.45));
        rect(img, 3, 15, W - 6, 1, mix(t.head2, 0x000000, 0.4));
        rect(img, 3, 16, W - 6, 1, t.dim);
        if (!pop) {
            String name = NAMES[month - 1];
            int width = name.length() * 12 - 2;
            text(img, name, (W - width) / 2 - 1, 1, 2, t.title, mix(t.head2, 0x000000, 0.5));
            sprite(img, t.sprite, 10, 5, t);
            sprite(img, t.sprite, W - 17, 5, t);
        }

        // Casillas
        for (int s = 0; s < 54; s++) {
            if (!used(s)) {
                continue;
            }
            int x = 7 + 18 * (s % 9), y = 17 + 18 * (s / 9);
            if (s == 49) {
                cellGold(img, x, y, t);
            } else {
                cell(img, x, y, t);
            }
        }

        if (preview) {
            Random colors = new Random(5);
            for (int s = 0; s < 54; s++) {
                if (used(s)) {
                    rect(img, 8 + 18 * (s % 9), 18 + 18 * (s / 9), 16, 16,
                            0x404040 + (colors.nextInt(0xb0) << 16) + (colors.nextInt(0xb0) << 8) + colors.nextInt(0xb0));
                }
            }
        }
        for (int y = TOP; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                img.setRGB(x, y, 0);
            }
        }
        return img;
    }

    /** El menú se pega en la imagen de 256x256 a esta distancia de la esquina: alrededor queda lugar para lo que sobresale. */
    static final int OX = 40;
    static final int OY = 12;

    static void shadowRect(BufferedImage img, int x, int y, int w, int h, int alpha) {
        for (int i = 0; i < w; i++) {
            for (int j = 0; j < h; j++) {
                if (x + i >= 0 && y + j >= 0 && x + i < img.getWidth() && y + j < img.getHeight()
                        && (img.getRGB(x + i, y + j) >>> 24) < alpha) {
                    img.setRGB(x + i, y + j, alpha << 24);
                }
            }
        }
    }

    /** Dibujito grande (cada cuadro x scale) con borde oscuro, brillo y sombra: parece un objeto que sobresale. */
    static void bigSprite(BufferedImage img, String[] rows, int x, int y, int scale, Theme t) {
        int n = 7 * scale + 4;
        BufferedImage tmp = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
        for (int r = 0; r < 7; r++) {
            for (int c = 0; c < 7; c++) {
                char ch = rows[r].charAt(c);
                int color = ch == 'a' ? t.sa : ch == 'b' ? t.sb : ch == 'c' ? t.sc : -1;
                if (color < 0) {
                    continue;
                }
                boolean up = r == 0 || rows[r - 1].charAt(c) == '.', left = c == 0 || rows[r].charAt(c - 1) == '.';
                boolean down = r == 6 || rows[r + 1].charAt(c) == '.', right = c == 6 || rows[r].charAt(c + 1) == '.';
                for (int i = 0; i < scale; i++) {
                    for (int j = 0; j < scale; j++) {
                        int shade = color;
                        if ((up && j == 0) || (left && i == 0)) {
                            shade = mix(color, 0xffffff, 0.4);
                        }
                        if ((down && j == scale - 1) || (right && i == scale - 1)) {
                            shade = mix(color, 0x000000, 0.35);
                        }
                        px(tmp, 2 + c * scale + i, 2 + r * scale + j, shade);
                    }
                }
            }
        }
        int outline = mix(t.bottom, 0x000000, 0.85);
        BufferedImage out = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if ((tmp.getRGB(i, j) >>> 24) != 0) {
                    out.setRGB(i, j, tmp.getRGB(i, j));
                    continue;
                }
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int a = i + d[0], b = j + d[1];
                    if (a >= 0 && b >= 0 && a < n && b < n && (tmp.getRGB(a, b) >>> 24) != 0) {
                        out.setRGB(i, j, 0xFF000000 | outline);
                        break;
                    }
                }
            }
        }
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if ((out.getRGB(i, j) >>> 24) != 0) {
                    int sx = x + i + 3, sy = y + j + 3;
                    if (sx >= 0 && sy >= 0 && sx < img.getWidth() && sy < img.getHeight() && (img.getRGB(sx, sy) >>> 24) < 110) {
                        img.setRGB(sx, sy, 110 << 24);
                    }
                }
            }
        }
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if ((out.getRGB(i, j) >>> 24) != 0 && x + i >= 0 && y + j >= 0 && x + i < img.getWidth() && y + j < img.getHeight()) {
                    img.setRGB(x + i, y + j, out.getRGB(i, j));
                }
            }
        }
    }

    /** Cinta con el nombre del mes que sobresale por arriba y por los lados del menú. */
    static void ribbon(BufferedImage img, int month, Theme t) {
        int x0 = OX - 10, x1 = OX + W + 10, y0 = OY - 8, y1 = OY + 16;
        int dark = mix(t.head2, 0x000000, 0.55);
        // colas dobladas, un poco más abajo y más oscuras, con muesca en V
        for (int side = 0; side < 2; side++) {
            int tx = side == 0 ? x0 - 7 : x1 - 1;
            rect(img, tx, y0 + 5, 8, y1 - y0 - 1, dark);
            for (int i = 0; i < 5; i++) {
                int nx = side == 0 ? tx + i : tx + 7 - i;
                for (int j = 0; j <= i; j++) {
                    img.setRGB(nx, y0 + 5 + (y1 - y0 - 1) / 2 + j - 0, 0);
                    img.setRGB(nx, y0 + 5 + (y1 - y0 - 1) / 2 - j, 0);
                }
            }
            rect(img, tx, y0 + 5, 8, 1, mix(dark, 0xffffff, 0.25));
        }
        // cuerpo con brillo arriba y sombra abajo
        for (int y = y0; y < y1; y++) {
            double k = (y - y0) / (double) (y1 - y0 - 1);
            int base = mix(t.head1, t.head2, k);
            rect(img, x0, y, x1 - x0, 1, k < 0.35 ? mix(base, 0xffffff, 0.16) : base);
        }
        rect(img, x0, y0, x1 - x0, 1, mix(t.head1, 0xffffff, 0.6));
        rect(img, x0, y0 + 1, x1 - x0, 1, mix(t.accent, 0xffffff, 0.3));
        rect(img, x0, y1 - 2, x1 - x0, 1, mix(t.head2, 0x000000, 0.4));
        rect(img, x0, y1 - 1, x1 - x0, 1, t.dim);
        rect(img, x0, y0, 1, y1 - y0, mix(t.accent, 0xffffff, 0.4));
        rect(img, x1 - 1, y0, 1, y1 - y0, mix(t.accent, 0x000000, 0.4));
        String name = NAMES[month - 1];
        int width = name.length() * 12 - 2;
        text(img, name, OX + (W - width) / 2 - 1, y0 + 5, 2, t.title, mix(t.head2, 0x000000, 0.5));
    }

    /** El fondo completo de un mes: menú + sombra + cinta + adornos que sobresalen. */
    static BufferedImage compose(int month, boolean preview) {
        Theme t = THEMES[month - 1];
        BufferedImage menu = draw(month, preview, true);
        BufferedImage img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
        // sombra del menú y de la cinta (cae hacia abajo y a la derecha)
        shadowRect(img, OX + 4, OY + 5, W, TOP - 5, 100);
        shadowRect(img, OX - 7, OY - 4, W + 20, 28, 100);
        for (int x = 0; x < W; x++) {
            for (int y = 0; y < TOP; y++) {
                img.setRGB(OX + x, OY + y, menu.getRGB(x, y));
            }
        }
        ribbon(img, month, t);
        // adornos grandes sobre la cinta y en las esquinas de abajo
        bigSprite(img, t.sprite, OX - 20, OY - 9, 3, t);
        bigSprite(img, t.sprite, OX + W - 5, OY - 9, 3, t);
        bigSprite(img, t.sprite, OX - 18, OY + TOP - 25, 3, t);
        bigSprite(img, t.sprite, OX + W - 7, OY + TOP - 25, 3, t);
        // dos más chicos saliendo de los costados
        bigSprite(img, t.sprite, OX - 14, OY + 52, 2, t);
        bigSprite(img, t.sprite, OX + W - 4, OY + 40, 2, t);
        return img;
    }
    /** Si existe pack/paint/mes-NN.png (704x500, dibujado a 4x) se usa ese en vez del mío. */
    static BufferedImage custom(Path base, int month) throws IOException {
        Path file = base.resolve("pack/paint/mes-" + String.format("%02d", month) + ".png");
        if (!Files.exists(file)) {
            return null;
        }
        BufferedImage big = ImageIO.read(file.toFile());
        if (big.getWidth() != W * SCALE || big.getHeight() < TOP * SCALE) {
            throw new IOException(file.getFileName() + " debe medir " + W * SCALE + " de ancho y al menos "
                    + TOP * SCALE + " de alto, y mide " + big.getWidth() + "x" + big.getHeight());
        }
        BufferedImage img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < W; x++) {
            for (int y = 0; y < TOP; y++) {
                img.setRGB(OX + x, OY + y, 0xFF000000 | big.getRGB(x * SCALE + SCALE / 2, y * SCALE + SCALE / 2));
            }
        }
        return img;
    }

    /** Alto que se muestra en las vistas previas (el menú, lo que sobresale y un poco de lo de abajo). */
    static final int CROP = 190;

    /** El fondo pegado sobre un gris de "juego" para ver cómo queda, agrandado scale veces. */
    static BufferedImage onGame(BufferedImage bg, int scale) {
        BufferedImage out = new BufferedImage(256 * scale, CROP * scale, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < out.getWidth(); x++) {
            for (int y = 0; y < out.getHeight(); y++) {
                int sx = x / scale, sy = y / scale;
                int game = ((sx / 8 + sy / 8) % 2 == 0) ? 0x4a4a4a : 0x444444;
                int p = bg.getRGB(sx, sy), a = p >>> 24;
                out.setRGB(x, y, a == 255 ? p & 0xFFFFFF : mix(game, p & 0xFFFFFF, a / 255.0));
            }
        }
        return out;
    }

    static BufferedImage big(BufferedImage small) {
        BufferedImage big = new BufferedImage(W * SCALE, TOP * SCALE, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < W * SCALE; x++) {
            for (int y = 0; y < TOP * SCALE; y++) {
                big.setRGB(x, y, small.getRGB(x / SCALE, y / SCALE) & 0xFFFFFF);
            }
        }
        return big;
    }

    static byte[] png(BufferedImage img) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    static void add(ZipOutputStream zip, String name, byte[] data) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(1767225600000L); // fecha fija: el zip sale igual cada vez
        zip.putNextEntry(entry);
        zip.write(data);
        zip.closeEntry();
    }

    public static void main(String[] args) throws Exception {
        Path base = Path.of(args.length > 0 ? args[0] : ".").toAbsolutePath().normalize();
        Files.createDirectories(base.resolve("pack/meses"));
        Files.createDirectories(base.resolve("pack/paint/plantillas"));
        Files.createDirectories(base.resolve("src/main/resources"));

        StringBuilder providers = new StringBuilder("    { \"type\": \"space\", \"advances\": { \"\\uF808\": -" + (8 + OX) + " } }");
        BufferedImage sheet = new BufferedImage(256 * 3 + 40, CROP * 4 + 50, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < sheet.getHeight(); y++) {
            for (int x = 0; x < sheet.getWidth(); x++) {
                sheet.setRGB(x, y, 0x202020);
            }
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            String mcmeta = """
                    {
                      "pack": {
                        "description": "NightCalendar - fondos del calendario (gratis, NightFox)",
                        "min_format": 46,
                        "max_format": 99
                      }
                    }
                    """;
            add(zip, "pack.mcmeta", mcmeta.getBytes(StandardCharsets.UTF_8));
            for (int month = 1; month <= 12; month++) {
                String nn = String.format("%02d", month);
                BufferedImage mine = custom(base, month);
                BufferedImage background = mine != null ? mine : compose(month, false);
                System.out.println("Mes " + nn + ": " + (mine != null ? "tu dibujo mes-" + nn + ".png" : "dibujo de NightFox"));
                add(zip, "assets/nightcalendar/textures/font/mes_" + nn + ".png", png(background));
                providers.append(",\n    { \"type\": \"bitmap\", \"file\": \"nightcalendar:font/mes_").append(nn)
                        .append(".png\", \"ascent\": " + (13 + OY) + ", \"height\": 256, \"chars\": [\"\\u").append(
                                String.format("E%03X", month)).append("\"] }");
                // Vistas previas y plantillas
                Files.write(base.resolve("pack/meses/mes-" + nn + ".png"), png(onGame(background, 3)));
                Files.write(base.resolve("pack/paint/plantillas/plantilla-" + nn + ".png"), png(big(draw(month, false))));
                BufferedImage view = onGame(mine != null ? background : compose(month, true), 1);
                int sx = 10 + (month - 1) % 3 * (256 + 10), sy = 10 + (month - 1) / 3 * (CROP + 10);
                for (int x = 0; x < view.getWidth(); x++) {
                    for (int y = 0; y < view.getHeight(); y++) {
                        sheet.setRGB(sx + x, sy + y, view.getRGB(x, y) & 0xFFFFFF);
                    }
                }
            }
            String font = "{\n  \"providers\": [\n" + providers + "\n  ]\n}\n";
            add(zip, "assets/nightcalendar/font/menu.json", font.getBytes(StandardCharsets.UTF_8));
        }
        byte[] zip = bytes.toByteArray();
        Files.write(base.resolve("pack/NightCalendar-pack.zip"), zip);
        Files.write(base.resolve("src/main/resources/NightCalendar-pack.zip"), zip);
        ImageIO.write(sheet, "png", base.resolve("pack/meses/todos-los-meses.png").toFile());

        StringBuilder sha = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-1").digest(zip)) {
            sha.append(String.format("%02x", b));
        }
        System.out.println("SHA1=" + sha);
    }
}
