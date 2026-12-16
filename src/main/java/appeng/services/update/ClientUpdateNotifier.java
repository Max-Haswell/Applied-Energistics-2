/*
 * This file is part of Applied Energistics 2.
 * Copyright (c) 2013 - 2015, AlgorithmX2, All rights reserved.
 *
 * Applied Energistics 2 is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Applied Energistics 2 is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Applied Energistics 2.  If not, see <http://www.gnu.org/licenses/lgpl>.
 */

package appeng.services.update;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.event.ClickEvent;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;

@SideOnly(Side.CLIENT)
public final class ClientUpdateNotifier {

    private static final ClientUpdateNotifier INSTANCE = new ClientUpdateNotifier();
    private static final AtomicBoolean REGISTERED = new AtomicBoolean();
    private static final AtomicBoolean CHECK_STARTED = new AtomicBoolean();
    private static final AtomicReference<UpdateChecker.UpdateInfo> PENDING_UPDATE = new AtomicReference<>();

    private ClientUpdateNotifier() {}

    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }

        MinecraftForge.EVENT_BUS.register(INSTANCE);
        FMLCommonHandler.instance().bus().register(INSTANCE);
    }

    @SubscribeEvent
    public void onPlayerJoinWorld(final EntityJoinWorldEvent event) {
        if (!event.world.isRemote || !(event.entity instanceof EntityPlayerSP)) {
            return;
        }

        if (CHECK_STARTED.compareAndSet(false, true)) {
            UpdateChecker.checkForClient(new UpdateChecker.UpdateListener() {
                @Override
                public void onUpdateAvailable(final UpdateChecker.UpdateInfo update) {
                    // The HTTP worker only publishes the result. Chat is changed from the client tick below.
                    PENDING_UPDATE.set(update);
                }
            });
        }
    }

    @SubscribeEvent
    public void onClientTick(final TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        final UpdateChecker.UpdateInfo update = PENDING_UPDATE.get();
        final EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
        if (update == null || player == null || player.worldObj == null || !player.worldObj.isRemote) {
            return;
        }

        if (PENDING_UPDATE.compareAndSet(update, null)) {
            player.addChatMessage(createUpdateMessage(update));
        }
    }

    private static ChatComponentText createUpdateMessage(final UpdateChecker.UpdateInfo update) {
        final ChatComponentText message = new ChatComponentText(
                "[AE2] Доступно обновление " + update.getTag() + ". ");
        message.getChatStyle().setColor(EnumChatFormatting.YELLOW);

        final ChatComponentText link = new ChatComponentText("Открыть страницу релизов");
        link.getChatStyle().setColor(EnumChatFormatting.AQUA);
        link.getChatStyle().setUnderlined(true);
        link.getChatStyle().setChatClickEvent(
                new ClickEvent(ClickEvent.Action.OPEN_URL, UpdateChecker.RELEASES_PAGE));
        message.appendSibling(link);
        return message;
    }
}
