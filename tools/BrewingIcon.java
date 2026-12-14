import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Rebuild the original ingredient hint with java tools/BrewingIcon.java from the mod root. */
public class BrewingIcon {
    private static final String[] BUDS = {
        "................",
        "................",
        ".....###........",
        "....#...#.......",
        "....#...#..##...",
        ".....###..#..#..",
        ".......#..#..#..",
        "...###.##.###...",
        "..#...#.#.#.....",
        "..#...#.##......",
        "...######.......",
        ".......#........",
        "......##........",
        "......###.......",
        "................",
        "................"
    };
    public static void main(String[] args) throws Exception {
        Path dir=Files.createDirectories(Path.of("src/main/resources/assets/pocketgrid/textures/gui/sprites"));
        var image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y=0; y<16; y++) {
            if (BUDS[y].length()!=16) throw new IllegalStateException("Bad sprite row " + y);
            for (int x=0; x<16; x++)
                if (BUDS[y].charAt(x)=='#') image.setRGB(x,y,0xff686868);
        }
        ImageIO.write(image,"png",dir.resolve("empty_slot_brewing_ingredient.png").toFile());
    }
}
