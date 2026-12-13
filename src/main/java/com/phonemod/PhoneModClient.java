package com.phonemod;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;

public class PhoneModClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        PhoneItem.openScreen = () -> Minecraft.getInstance().setScreen(new PhoneScreen());
    }
}
