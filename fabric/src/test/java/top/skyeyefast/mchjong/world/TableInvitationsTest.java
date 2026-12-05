package top.skyeyefast.mchjong.world;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class TableInvitationsTest {
    @Test void invitationIsBoundToItsRecipientAndExpiresAtTheExactDeadline() {
        UUID sender = UUID.randomUUID(), recipient = UUID.randomUUID();
        var invitation = new TableInvitations.Invitation(sender, recipient, UUID.randomUUID(),
            Level.OVERWORLD, BlockPos.ZERO, 1200, false);
        assertTrue(invitation.validFor(recipient, 1199));
        assertFalse(invitation.validFor(recipient, 1200));
        assertFalse(invitation.validFor(recipient, 1201));
        assertFalse(invitation.validFor(sender, 0));
        assertFalse(invitation.validFor(UUID.randomUUID(), 0));
        assertFalse(invitation.validFor(null, 0));
    }

    @Test void loadsLegacy0120WorldSettings(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("mchjong-world.toml");
        try (var input = TableInvitationsTest.class.getResourceAsStream("/legacy-replays/mchjong-world.toml")) {
            Files.copy(java.util.Objects.requireNonNull(input), file);
        }
        assertEquals(WorldSettings.Policy.DEFAULT, new WorldSettings(file).policy());
    }
}
