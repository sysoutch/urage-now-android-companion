package com.uragestudio.companion;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import java.util.function.Consumer;

/** Owns one document-picker request and returns a persistable image URI. */
final class ImagePickerController {
    private static final int PICK_IMAGE = 7311;
    private final Activity activity;
    private Consumer<Uri> pendingResult;

    ImagePickerController(Activity activity) {
        this.activity = activity;
    }

    void pick(Consumer<Uri> result) {
        pendingResult = result;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .setType("image/*")
            .addCategory(Intent.CATEGORY_OPENABLE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        activity.startActivityForResult(intent, PICK_IMAGE);
    }

    boolean handleActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != PICK_IMAGE) return false;
        Consumer<Uri> callback = pendingResult;
        pendingResult = null;
        Uri uri = resultCode == Activity.RESULT_OK && data != null ? data.getData() : null;
        if (uri != null && callback != null) callback.accept(uri);
        return true;
    }
}
