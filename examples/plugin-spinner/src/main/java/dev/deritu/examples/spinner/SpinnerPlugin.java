package dev.deritu.examples.spinner;

import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.plugin.Plugin;
import dev.deritu.blockgine.plugin.PluginContext;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.ModelRenderer;

public final class SpinnerPlugin implements Plugin {
    @Override
    public void enable(PluginContext context) {
        context.addComponent("spinner", Spinner.class);
        context.addItem("surprise wall", entity -> {
            Spinner spinner = entity.add(new Spinner());
            spinner.turn = "turn " + entity.id();
            spinner.back = "back " + entity.id();
            // The mover of the engine does the rest: it pushes players and everybody sees it.
            Mover mover = entity.add(new Mover());
            mover.on = spinner.turn;
            mover.off = spinner.back;
            mover.turn = 180;
            mover.seconds = 1.5f;
            entity.add(new ModelRenderer("crystal-depths:models/wall.blocks"));
            BoxCollider box = entity.add(new BoxCollider(4, 4, 1));
            box.followTurn = true;
        });
    }
}
