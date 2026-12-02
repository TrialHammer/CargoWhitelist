package ink.ziip.cargowhitelist;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WhitelistUpdateTaskTest {
    @Test
    void readsCompleteValidSnapshot() throws IOException {
        assertEquals(Set.of("Alice", "#Bob"), WhitelistUpdateTask.parseNames("""
                [{"ID":"Alice"},{"ID":"#Bob"},{"ID":"Alice"}]
                """));
        assertEquals(Set.of(), WhitelistUpdateTask.parseNames("[]"));
    }

    @Test
    void rejectsInvalidSnapshotInsteadOfApplyingValidPrefix() {
        for (String invalid : new String[]{"null", "[{\"ID\":\"Alice\"},{}]",
                "[{\"ID\":5}]", "[{\"ID\":\"not a player name\"}]", "[null]"}) {
            assertThrows(IOException.class, () -> WhitelistUpdateTask.parseNames(invalid));
        }
    }
}
