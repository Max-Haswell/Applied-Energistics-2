package appeng.container;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import org.junit.Test;

import appeng.container.sync.SyncEndpoint;
import appeng.container.sync.SyncManager;
import appeng.container.sync.SyncRegistrar;
import io.netty.buffer.ByteBuf;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class AEBaseContainerSyncCompatibilityTest {

    @Test
    public void exposesContainerSyncApiUsedByBundledClasses() throws Exception {
        final Method registrar = AEBaseContainer.class.getDeclaredMethod("syncRegistrar");
        final Method manager = AEBaseContainer.class.getDeclaredMethod("getSyncManager");
        final Method receive = AEBaseContainer.class.getDeclaredMethod(
                "receiveSyncData",
                SyncEndpoint.class,
                ByteBuf.class);

        assertEquals(SyncRegistrar.class, registrar.getReturnType());
        assertTrue("syncRegistrar must be protected", Modifier.isProtected(registrar.getModifiers()));
        assertTrue("syncRegistrar must be final", Modifier.isFinal(registrar.getModifiers()));
        assertEquals(SyncManager.class, manager.getReturnType());
        assertTrue("getSyncManager must be public", Modifier.isPublic(manager.getModifiers()));
        assertEquals(void.class, receive.getReturnType());
        assertTrue("receiveSyncData must be public", Modifier.isPublic(receive.getModifiers()));
    }
}
