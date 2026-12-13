package com.phonemod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The phone screen: type a friend's name, then call or text them. */
public class PhoneScreen extends Screen {
    private EditBox nameBox;
    private EditBox messageBox;

    public PhoneScreen() {
        super(Component.literal("Phone"));
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int y = this.height / 2 - 90;

        addRenderableWidget(new StringWidget(cx - 80, y, 160, 12, Component.literal("Phone"), this.font).alignCenter());

        nameBox = new EditBox(this.font, cx - 80, y + 20, 160, 20, Component.literal("Friend"));
        nameBox.setHint(Component.literal("Friend's name"));
        nameBox.setMaxLength(16);
        addRenderableWidget(nameBox);

        addRenderableWidget(Button.builder(Component.literal("Call"), b -> call())
                .bounds(cx - 80, y + 45, 76, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Hang Up"), b -> send("phone hangup"))
                .bounds(cx + 4, y + 45, 76, 20).build());

        messageBox = new EditBox(this.font, cx - 80, y + 75, 160, 20, Component.literal("Message"));
        messageBox.setHint(Component.literal("Type a message"));
        messageBox.setMaxLength(200);
        addRenderableWidget(messageBox);

        addRenderableWidget(Button.builder(Component.literal("Send Text"), b -> sendText())
                .bounds(cx - 80, y + 100, 160, 20).build());

        addRenderableWidget(Button.builder(Component.literal("Answer"), b -> send("phone answer"))
                .bounds(cx - 80, y + 130, 76, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Decline"), b -> send("phone decline"))
                .bounds(cx + 4, y + 130, 76, 20).build());
    }

    private String friend() {
        String n = nameBox.getValue().trim().replaceAll("[^A-Za-z0-9_]", "");
        return n.isEmpty() ? null : n;
    }

    private void call() {
        String n = friend();
        if (n != null) send("phone call " + n);
    }

    private void sendText() {
        String n = friend();
        String m = messageBox.getValue().replace('\n', ' ').trim();
        if (n != null && !m.isEmpty()) {
            send("phone text " + n + " " + m);
            messageBox.setValue("");
        }
    }

    private void send(String command) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.connection.sendCommand(command);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
