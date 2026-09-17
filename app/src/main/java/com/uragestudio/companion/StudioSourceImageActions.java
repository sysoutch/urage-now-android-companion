package com.uragestudio.companion;

import android.app.Activity;
import android.widget.Button;
import android.content.Intent;
import android.net.Uri;
import android.widget.Spinner;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.json.JSONException;
import org.json.JSONObject;

/** Owns camera/gallery source acquisition and source-aware prompt actions for mobile Studios. */
final class StudioSourceImageActions {
    private final Activity activity;
    private final ExecutorService executor;
    private final android.os.Handler main;
    private final Supplier<DashboardApi> dashboardApi;
    private final Supplier<MatrixSdkRelayClient> matrixRelay;
    private final Supplier<Boolean> usesMatrix;
    private final Consumer<String> status;
    private final CameraCaptureController camera;

    private final ImagePickerController imagePicker;
    StudioSourceImageActions(
        Activity activity, ExecutorService executor, android.os.Handler main,
        Supplier<DashboardApi> dashboardApi, Supplier<MatrixSdkRelayClient> matrixRelay,
        Supplier<Boolean> usesMatrix, Consumer<String> status, CameraCaptureController camera, ImagePickerController imagePicker
    ) {
        this.activity = activity;
        this.executor = executor;
        this.main = main;
        this.dashboardApi = dashboardApi;
        this.matrixRelay = matrixRelay;
        this.usesMatrix = usesMatrix;
        this.status = status;
        this.camera = camera;
        this.imagePicker = imagePicker;
    }
    void capture(boolean frontFacing, Consumer<MediaItem> onCaptured, boolean stripMetadata) {
        if (usesMatrix.get()) {
            if (matrixRelay.get() == null) {
                status.accept("Configure the Matrix Internet connection before capturing a source image.");
                return;
            }
            captureLocal(frontFacing, onCaptured);
            return;
        }
        DashboardApi api = dashboardApi.get();
        if (api == null) {
            status.accept("Pair with the dashboard before importing a camera image.");
            return;
        }
        try {
            camera.capture(frontFacing, uri -> {
                status.accept("Importing captured image…");
                executor.execute(() -> {
                    try {
                        String fileName = AndroidMediaStore.queryDisplayName(activity.getContentResolver(), uri);
                        MediaItem item = api.uploadImage(activity.getContentResolver(), uri, fileName, "image/jpeg", stripMetadata);
                        main.post(() -> {
                            onCaptured.accept(item);
                            status.accept("Captured image imported.");
                        });
                    } catch (Exception error) {
                        main.post(() -> status.accept(message(error, "Could not import the captured image.")));
                    }
                });
            });
        } catch (Exception error) {
            status.accept(message(error, "Could not open the camera."));
        }
    }

    void pickImage(boolean stripMetadata, Consumer<MediaItem> onPicked) {
        imagePicker.pick(uri -> {
            try {
                activity.getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {}
            String fileName = AndroidMediaStore.queryDisplayName(activity.getContentResolver(), uri);
            if (usesMatrix.get()) {
                MediaItem item = new MediaItem(
                    "local-" + System.currentTimeMillis(), "image", fileName, fileName,
                    Long.toString(System.currentTimeMillis()), uri.toString(), uri.toString(), "local", -1
                );
                onPicked.accept(item);
                status.accept("Selected image ready for encrypted Matrix upload.");
                return;
            }
            DashboardApi api = dashboardApi.get();
            if (api == null) {
                status.accept("Pair with the dashboard before importing an image.");
                return;
            }
            status.accept("Importing selected image?");
            executor.execute(() -> {
                try {
                    String contentType = activity.getContentResolver().getType(uri);
                    MediaItem item = api.uploadImage(activity.getContentResolver(), uri, fileName, contentType, stripMetadata);
                    main.post(() -> {
                        onPicked.accept(item);
                        status.accept("Selected image added as a source.");
                    });
                } catch (Exception error) {
                    main.post(() -> status.accept(message(error, "Could not import the selected image.")));
                }
            });
        });
    }
    void interpret(
        List<MediaItem> images, String mode, String currentPrompt, boolean combineSources,
        Consumer<String> onPrompt, Consumer<String> onError, Runnable onFinished
    ) {
        if (images.isEmpty()) {
            completeInterpretation(onError, onFinished, "Add at least one source image first.");
            return;
        }
        if (usesMatrix.get()) {
            MatrixSdkRelayClient relay = matrixRelay.get();
            if (relay == null) {
                completeInterpretation(onError, onFinished, "Configure the Matrix Internet connection before interpreting images.");
                return;
            }
            status.accept("Interpreting " + images.size() + " source image(s) through Matrixâ€¦");
            executor.execute(() -> {
                try {
                    AtomicBoolean promptDelivered = new AtomicBoolean(false);
                    String interpreted = relay.interpretImages(images, mode, currentPrompt, combineSources, prompt -> {
                        promptDelivered.set(true);
                        main.post(() -> onPrompt.accept(prompt));
                    });
                    main.post(() -> {
                        if (!promptDelivered.get()) onPrompt.accept(interpreted);
                        status.accept("Image interpretation added to the prompt.");
                        onFinished.run();
                    });
                } catch (Exception error) {
                    main.post(() -> completeInterpretation(onError, onFinished, message(error, "Matrix image interpretation failed.")));
                }
            });
            return;
        }
        DashboardApi api = dashboardApi.get();
        if (api == null) {
            completeInterpretation(onError, onFinished, "Image interpretation requires a paired dashboard.");
            return;
        }
        status.accept("Interpreting " + images.size() + " source image(s)…");
        executor.execute(() -> {
            try {
                String interpreted = api.interpretImages(images, mode, currentPrompt, combineSources);
                main.post(() -> {
                    onPrompt.accept(interpreted);
                    status.accept("Image interpretation added to the prompt.");
                    onFinished.run();
                });
            } catch (Exception error) {
                main.post(() -> completeInterpretation(onError, onFinished, message(error, "Image interpretation failed.")));
            }
        });
    }

    private void completeInterpretation(Consumer<String> onError, Runnable onFinished, String message) {
        status.accept(message);
        onError.accept(message);
        onFinished.run();
    }

    void improvePrompt(String prompt, String negativePrompt, String instructions, Consumer<String> onPrompt) {
        if (prompt.isBlank()) {
            status.accept("Enter a prompt to improve first.");
            return;
        }
        if (usesMatrix.get()) {
            MatrixSdkRelayClient relay = matrixRelay.get();
            if (relay == null) {
                status.accept("Configure the Matrix Internet connection before improving the prompt.");
                return;
            }
            status.accept("Improving the Image Studio prompt through Matrixâ€¦");
            executor.execute(() -> {
                try {
                    String improved = relay.improveImagePrompt(prompt, negativePrompt, instructions);
                    main.post(() -> {
                        onPrompt.accept(improved);
                        status.accept("Prompt improved.");
                    });
                } catch (Exception error) {
                    main.post(() -> status.accept(message(error, "Matrix prompt improvement failed.")));
                }
            });
            return;
        }
        DashboardApi api = dashboardApi.get();
        if (api == null) {
            status.accept("Prompt improvement requires a paired dashboard.");
            return;
        }
        status.accept("Improving the Image Studio prompt…");
        executor.execute(() -> {
            try {
                String improved = api.improveImagePrompt(prompt, negativePrompt, instructions);
                main.post(() -> {
                    onPrompt.accept(improved);
                    status.accept("Prompt improved.");
                });
            } catch (Exception error) {
                main.post(() -> status.accept(message(error, "Prompt improvement failed.")));
            }
        });
    }

    @SuppressWarnings("unchecked")
    void loadChoices(List<MediaItem> images, Spinner spinner, Button trigger, String emptyLabel) {
        if (usesMatrix.get()) {
            images.clear();
            images.addAll(new MatrixMediaGalleryStore(activity).list("image"));
            replaceChoices(images, spinner, emptyLabel);
            status.accept("Loaded " + images.size() + " local Matrix source image(s).");
            return;
        }
        DashboardApi api = dashboardApi.get();
        if (api == null) return;
        trigger.setEnabled(false);
        executor.execute(() -> {
            try {
                DashboardApi.MediaPage page = api.listMedia("image", null, 18);
                main.post(() -> {
                    images.clear();
                    images.addAll(page.items());
                    replaceChoices(images, spinner, emptyLabel);
                    trigger.setEnabled(true);
                    status.accept("Loaded " + images.size() + " recent source image(s).");
                });
            } catch (Exception error) {
                main.post(() -> {
                    trigger.setEnabled(true);
                    status.accept(message(error, "Could not load source images."));
                });
            }
        });
    }

    void put(JSONObject options, MediaItem source) throws JSONException {
        if (source == null) return;
        if (usesMatrix.get() && ("local".equals(source.source()) || "matrix".equals(source.source()))) {
            options.put("sourceImageUri", source.downloadUrl());
            options.put("sourceImageFileName", source.fileName());
            return;
        }
        options.put("imageId", source.id()).put("imageFileName", source.fileName());
    }

    private void captureLocal(boolean frontFacing, Consumer<MediaItem> onCaptured) {
        try {
            camera.capture(frontFacing, uri -> {
                String fileName = AndroidMediaStore.queryDisplayName(activity.getContentResolver(), uri);
                MediaItem item = new MediaItem(
                    "local-" + System.currentTimeMillis(), "image", fileName, fileName,
                    Long.toString(System.currentTimeMillis()), uri.toString(), uri.toString(),
                    "local", -1
                );
                onCaptured.accept(item);
                status.accept("Captured image ready for encrypted Matrix upload.");
            });
        } catch (Exception error) {
            status.accept(message(error, "Could not open the camera."));
        }
    }

    @SuppressWarnings("unchecked")
    private void replaceChoices(List<MediaItem> images, Spinner spinner, String emptyLabel) {
        StyledSpinnerAdapter<String> adapter = (StyledSpinnerAdapter<String>) spinner.getAdapter();
        adapter.clear();
        adapter.add(emptyLabel);
        for (MediaItem item : images) adapter.add(item.title().isEmpty() ? item.fileName() : item.title());
        adapter.notifyDataSetChanged();
        spinner.setSelection(0);
    }

    private String message(Exception error, String fallback) {
        return error.getMessage() == null ? fallback : error.getMessage();
    }
}
