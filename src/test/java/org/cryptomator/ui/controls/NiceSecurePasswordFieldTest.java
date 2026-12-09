package org.cryptomator.ui.controls;

import org.cryptomator.JavaFXUtil;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javafx.scene.Node;
import javafx.scene.control.ToggleButton;

import java.util.ResourceBundle;

public class NiceSecurePasswordFieldTest {

@BeforeAll
public static void initJavaFx() throws InterruptedException {
var isRunning = JavaFXUtil.startPlatform();
Assumptions.assumeTrue(isRunning);
}

@Test
@DisplayName("reveal toggle has the translated accessible text")
public void revealButtonHasAccessibleText() {
var field = new NiceSecurePasswordField();

Node button = field.lookup(".reveal-button");

Assertions.assertInstanceOf(ToggleButton.class, button);
var expected = ResourceBundle.getBundle("i18n.strings").getString("generic.button.revealPassword");
Assertions.assertEquals(expected, button.getAccessibleText());
Assertions.assertFalse(expected.isBlank());
}

@Test
@DisplayName("reveal toggle keeps focus traversal off")
public void revealButtonStaysOutOfFocusTraversal() {
var field = new NiceSecurePasswordField();

Assertions.assertFalse(field.lookup(".reveal-button").isFocusTraversable());
}

}