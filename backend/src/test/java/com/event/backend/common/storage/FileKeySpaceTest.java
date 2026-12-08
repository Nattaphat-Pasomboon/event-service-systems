package com.event.backend.common.storage;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class FileKeySpaceTest {

    private final UUID owner = UUID.randomUUID();
    private final FileKeySpace document = FileKeySpace.ORGANIZER_DOCUMENT;

    @Test
    void createdKeyBelongsOnlyToItsOwner() {
        String key = document.create(owner, "png");

        assertThat(key).startsWith("organizer/" + owner + "/").endsWith(".png");
        assertThat(document.isOwnedBy(key, owner)).isTrue();
        assertThat(document.isOwnedBy(key, UUID.randomUUID())).isFalse();
    }

    @Test
    void onlyKeyMadeByTheSystemCountsAsGenerated() {
        assertThat(document.isGenerated(document.create(owner, "jpg"))).isTrue();
        assertThat(document.isGenerated("organizer/mock/id-card.pdf")).isFalse();
    }

    @Test
    void keyThatEscapesTheOwnerFolderIsRejected() {
        String other = document.create(UUID.randomUUID(), "pdf");

        assertThat(document.isOwnedBy("organizer/" + owner + "/../../" + other, owner)).isFalse();
        assertThat(document.isOwnedBy("organizer/" + owner + "/id-card.pdf", owner)).isFalse();
    }

    @Test
    void documentAndImageKeyAreNotInterchangeable() {
        FileKeySpace image = FileKeySpace.EVENT_IMAGE;

        assertThat(image.isOwnedBy(image.create(owner, "webp"), owner)).isTrue();
        assertThat(image.isOwnedBy(document.create(owner, "png"), owner)).isFalse();
        assertThat(image.isOwnedBy(image.create(owner, "pdf"), owner)).isFalse();
    }
}
