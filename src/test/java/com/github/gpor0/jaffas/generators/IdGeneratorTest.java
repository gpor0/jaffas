package com.github.gpor0.jaffas.generators;

import com.github.gpor0.jaffas.exceptions.UnknownManagedException;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

public class IdGeneratorTest {

    @Test
    public void shouldKeepProducingPreviouslyIssuedIds() {
        // values recorded from the implementation before the guard index fix
        assertEquals("UgkiXxi5ox", new IdGenerator(10).encrypt(1));
        assertEquals("tjdcj56i7L", new IdGenerator(10).encrypt(42));
        assertEquals("rczA865jaT", new IdGenerator(10).encrypt(123456789));
        assertEquals("cx8yrj6yjc", new IdGenerator(10).encrypt(2147483646L));
        assertEquals("eFqBBqKH8aTer5azrjqTBx6HXayRXF", new IdGenerator(30).encrypt(2_000_000_000L));
        assertEquals("exp6FRkikAUzcxKbFEaq", new IdGenerator(20).encrypt(5, 7));
    }

    @Test
    public void shouldEncryptNumbersThatOverflowGuardIndex() {
        IdGenerator generator = new IdGenerator(30);
        String hash = generator.encrypt(3_000_000_000L);
        assertEquals(30, hash.length());
        assertArrayEquals(new long[]{3_000_000_000L}, generator.decrypt(hash));
    }

    @Test
    public void shouldGeneratePrefixedIdLongerThanOneHash() {
        String yr = String.valueOf(LocalDateTime.now().getYear() % 100);
        String id = IdGenerator.getPrefixedTimedId(20, "A", null);
        assertEquals(20, id.length());
        assertTrue(id.startsWith("A" + yr));
    }

    @Test
    public void shouldGeneratePrefixedIdOfRequestedLength() {
        assertEquals(14, IdGenerator.getPrefixedTimedId(14, "INV", null).length());
    }

    @Test
    public void shouldRejectLengthWithoutRoomForRandomPart() {
        assertThrows(IllegalArgumentException.class, () -> IdGenerator.getPrefixedTimedId(4, "INV", null));
        assertThrows(IllegalArgumentException.class, () -> IdGenerator.getPrefixedTimedId(5, "INV", null));
    }

    @Test
    public void shouldReportNoCodesLeftFaultCode() {
        UnknownManagedException e = assertThrows(UnknownManagedException.class,
                () -> IdGenerator.getPrefixedTimedId(8, "INV", code -> "taken"));
        assertEquals("errors.noCodesLeft", e.getFaultCode());
    }
}
