package io.github.hazelcaffe.endermcp.game;

import io.github.hazelcaffe.endermcp.game.TextCapture.Piece;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ScreenTextTest {
    @Test void slotNumbersAreShortened() {
        assertEquals("", ScreenReader.ranges(List.of()));
        assertEquals("5", ScreenReader.ranges(List.of(5)));
        assertEquals("0-2,4,7-8", ScreenReader.ranges(List.of(0, 1, 2, 4, 7, 8)));
    }

    @Test void piecesOfOneLineAreJoined() {
        List<Piece> out = TextCapture.join(List.of(new Piece("Furn", 10, 5, 20), new Piece("ace", 30, 5, 15), new Piece("Inventory", 10, 60, 40), new Piece("far", 90, 60, 10)));
        assertEquals(List.of("Furnace", "Inventory", "far"), out.stream().map(Piece::text).toList());
        assertEquals(35, out.getFirst().width());
    }
}
