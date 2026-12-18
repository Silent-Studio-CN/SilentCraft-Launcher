// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.ui;

import com.jfoenix.controls.JFXButton;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import org.jackhuang.hmcl.game.HMCLGameInstance;
import org.jackhuang.hmcl.game.ModMismatchDetector;
import org.jackhuang.hmcl.setting.StyleSheets;
import org.jackhuang.hmcl.task.Schedulers;
import org.jetbrains.annotations.NotNullByDefault;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.jackhuang.hmcl.util.i18n.I18n.i18n;

/// Separate themed assistant window attached to the right edge of the crash window.
@NotNullByDefault
public final class ModFixWindow {
    private ModFixWindow() {
    }

    /// Shows the repair assistant next to the crash window.
    public static void show(Stage crashWindow, HMCLGameInstance instance, ModMismatchDetector.Mismatch mismatch) {
        Stage panel = new Stage(StageStyle.TRANSPARENT);
        panel.initOwner(crashWindow);
        panel.setTitle(i18n("game.mod_mismatch.assistant"));
        panel.setResizable(false);
        panel.setOnCloseRequest(event -> event.consume());

        Label title = new Label(i18n("game.mod_mismatch.assistant"));
        title.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: -monet-on-surface;");
        HBox header = new HBox(title);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(12, 14, 0, 15));

        Label detection = new Label(i18n("game.mod_mismatch.detected"));
        detection.setStyle("-fx-font-size: 15px; -fx-font-weight: bold; -fx-text-fill: -monet-on-surface;");
        Label detail = new Label(mismatch.conflicts()
                ? i18n("game.mod_mismatch.conflict", mismatch.mod(), mismatch.dependency(),
                        mismatch.required(), mismatch.current())
                : i18n("game.mod_mismatch.message", mismatch.mod(), mismatch.dependency(),
                        mismatch.required(), mismatch.current()));
        detail.setWrapText(true);
        detail.setStyle("-fx-text-fill: -monet-on-surface;");
        Label fix = new Label(mismatch.conflicts()
                ? i18n("game.mod_mismatch.conflict_fix", mismatch.fixTarget())
                : i18n("game.mod_mismatch.fix", mismatch.fixTarget()));
        fix.setWrapText(true);
        fix.setStyle("-fx-text-fill: -monet-on-surface;");

        JFXButton install = FXUtils.newRaisedButton(i18n("game.mod_mismatch.install"));
        install.setMaxWidth(Double.MAX_VALUE);
        install.setOnAction(event -> {
            install.setDisable(true);
            install.setText(i18n("game.mod_mismatch.fixing"));
            CompletableFuture.runAsync(() -> ModMismatchDetector.installFix(instance, mismatch))
                    .whenComplete((ignored, throwable) -> Schedulers.javafx().execute(() -> {
                        if (throwable == null) {
                            Controllers.showToast(i18n("game.mod_mismatch.fixed", mismatch.fixTarget()));
                            install.setDisable(false);
                            install.setText(i18n("game.mod_mismatch.install"));
                        } else {
                            Throwable cause = throwable instanceof CompletionException && throwable.getCause() != null
                                    ? throwable.getCause() : throwable;
                            install.setDisable(false);
                            install.setText(i18n("game.mod_mismatch.install"));
                            Controllers.dialog(cause.getMessage() != null ? cause.getMessage() : cause.toString(),
                                    i18n("game.mod_mismatch.fix_failed"),
                                    org.jackhuang.hmcl.ui.construct.MessageDialogPane.MessageType.ERROR);
                        }
                    }));
        });

        JFXButton remove = new JFXButton(i18n("game.mod_mismatch.remove"));
        remove.setMaxWidth(Double.MAX_VALUE);
        remove.setStyle("-fx-background-color: -monet-surface-variant; -fx-text-fill: -monet-on-surface;");
        remove.setOnAction(event -> {
            try {
                Path mods = instance.getRunDirectory().resolve("mods");
                if (Files.isDirectory(mods)) {
                    try (var stream = Files.list(mods)) {
                        for (Path file : stream.filter(path -> path.getFileName().toString()
                                .toLowerCase(java.util.Locale.ROOT).contains(mismatch.fixTarget().toLowerCase(java.util.Locale.ROOT)))
                                .toList()) {
                            Files.deleteIfExists(file);
                        }
                    }
                }
                Controllers.showToast(i18n("game.mod_mismatch.removed"));
                panel.hide();
            } catch (Exception e) {
                Controllers.dialog(e.getMessage(), i18n("install.failed"),
                        org.jackhuang.hmcl.ui.construct.MessageDialogPane.MessageType.ERROR);
            }
        });

        VBox body = new VBox(12, detection, detail, fix, install, remove);
        body.setPadding(new Insets(8, 16, 16, 16));
        body.setStyle("-fx-background-color: -monet-surface; -fx-background-radius: 0 0 10 10;");
        VBox.setVgrow(fix, Priority.ALWAYS);

        VBox card = new VBox(header, body);
        card.setStyle("-fx-background-color: -monet-surface; -fx-background-radius: 10; "
                + "-fx-border-color: -monet-outline-variant; -fx-border-radius: 10; -fx-border-width: 1;");

        StackPane root = new StackPane(card);
        root.setPadding(new Insets(1));
        root.setStyle("-fx-background-color: transparent;");

        Scene scene = new Scene(root, 340, 330);
        scene.setFill(Color.TRANSPARENT);
        StyleSheets.init(scene);
        panel.setScene(scene);

        ChangeListener<Number> follow = (observable, oldValue, newValue) -> position(panel, crashWindow);
        crashWindow.xProperty().addListener(follow);
        crashWindow.yProperty().addListener(follow);
        crashWindow.widthProperty().addListener(follow);
        crashWindow.heightProperty().addListener(follow);
        crashWindow.setOnHidden(event -> panel.hide());

        panel.setOnShown(event -> position(panel, crashWindow));
        panel.show();
        position(panel, crashWindow);
    }

    /// Places the compact assistant beside the crash window, vertically centered.
    private static void position(Stage panel, Stage crashWindow) {
        panel.setX(crashWindow.getX() + crashWindow.getWidth() + 10);
        panel.setY(crashWindow.getY() + Math.max(0, (crashWindow.getHeight() - panel.getHeight()) / 2));
    }
}
