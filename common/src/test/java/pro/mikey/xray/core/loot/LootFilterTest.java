package pro.mikey.xray.core.loot;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class LootFilterTest {
    @Test
    void showsMatchingLoot() {
        assertTrue(LootFilter.ALL.shows(LootState.UNLOOTED) && LootFilter.ALL.shows(LootState.LOOTED));
        assertTrue(LootFilter.UNLOOTED.shows(LootState.UNLOOTED));
        assertFalse(LootFilter.UNLOOTED.shows(LootState.LOOTED));
        assertTrue(LootFilter.LOOTED.shows(LootState.LOOTED));
        assertFalse(LootFilter.LOOTED.shows(LootState.UNLOOTED));
    }

    @Test
    void cyclesThroughEveryFilter() {
        assertEquals(LootFilter.UNLOOTED, LootFilter.ALL.next());
        assertEquals(LootFilter.LOOTED, LootFilter.UNLOOTED.next());
        assertEquals(LootFilter.ALL, LootFilter.LOOTED.next());
    }

    @Test
    void readsBackItsOwnIds() {
        for (LootFilter filter : LootFilter.values()) {
            assertEquals(filter, LootFilter.fromId(filter.id()));
        }

        assertEquals(LootFilter.ALL, LootFilter.fromId("nonsense"));
    }
}
