package com.gamerforea.ae;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import org.junit.Test;

import net.minecraftforge.event.world.WorldEvent;

import static org.junit.Assert.assertTrue;

public class ModUtilsWorldUnloadHandlerTest {

    @Test
    public void exposesSubscriberToFmlGeneratedEventInvoker() throws Exception {
        final Class<?> handler = Class.forName(
                "com.gamerforea.ae.ModUtils$WorldUnloadHandler",
                false,
                getClass().getClassLoader());
        final Method onWorldUnload = handler.getDeclaredMethod("onWorldUnload", WorldEvent.Unload.class);

        assertTrue("event subscriber class must be public", Modifier.isPublic(handler.getModifiers()));
        assertTrue("event subscriber must be static", Modifier.isStatic(handler.getModifiers()));
        assertTrue("subscribed event method must be public", Modifier.isPublic(onWorldUnload.getModifiers()));
    }
}
