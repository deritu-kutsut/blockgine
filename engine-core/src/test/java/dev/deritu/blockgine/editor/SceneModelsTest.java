package dev.deritu.blockgine.editor;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.BakedMesh;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.Test;

/** The models of the editor, with another thread that works when the test says so. */
class SceneModelsTest {
    private final Deque<Runnable> work = new ArrayDeque<>();
    private int version;
    private final AssetDatabase assets = new AssetDatabase();
    private final SceneModels models = new SceneModels(new EditorHost() {
        @Override
        public AssetDatabase assets() {
            return assets;
        }

        @Override
        public SceneSerializer serializer() {
            return new SceneSerializer();
        }

        @Override
        public List<Item> palette() {
            return List.of();
        }

        @Override
        public String preview(Entity entity) {
            return null;
        }

        @Override
        public String original() {
            return null;
        }

        @Override
        public void save(String scene) {}

        @Override
        public void play(boolean open) {}

        @Override
        public void exit() {}

        @Override
        public Executor worker() {
            return work::add;
        }

        @Override
        public int version() {
            return version;
        }
    });

    SceneModelsTest() {
        assets.mount("test", path -> path.equals("a.obj") ? "v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n".getBytes(StandardCharsets.UTF_8) : null);
    }

    private void work() {
        while (!work.isEmpty()) work.poll().run();
    }

    @Test
    void itIsThereWhenItWasRead() {
        assertNull(models.get("test:a.obj"));
        assertNull(models.get("test:a.obj"));
        assertEquals(1, work.size(), "only once");
        assertTrue(models.making("test:a.obj"));
        assertFalse(models.ready());
        work();
        int before = models.changes();
        assertNull(models.update());
        assertTrue(models.changes() > before && models.ready());
        assertNotNull(models.get("test:a.obj"));
        assertFalse(models.making("test:a.obj"));
    }

    @Test
    void aDamagedOneSaysSoOnce() {
        assertNull(models.get("test:gone.obj"));
        work();
        assertNotNull(models.update());
        assertNull(models.update());
        assertNull(models.get("test:gone.obj"));
        assertTrue(models.ready() && work.isEmpty(), "it is not tried in every frame");
    }

    @Test
    void theOldOnesStayUntilAllTheNewOnesAreThere() {
        models.get("test:a.obj");
        work();
        models.update();
        BakedMesh before = models.get("test:a.obj");
        version++;
        models.update();
        assertSame(before, models.get("test:a.obj"));
        assertEquals(0, models.renewals());
        work();
        models.update();
        assertEquals(1, models.renewals());
        assertNotSame(before, models.get("test:a.obj"));
    }
}
