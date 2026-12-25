package dev.deritu.crystaldepths;

import static org.junit.jupiter.api.Assertions.*;

import dev.deritu.blockgine.minecraft.Mobs;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Scene;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The enemies and helpers that jump, in a match of teams. */
class AgileTeamsTest {
    private static Foe zombie(Scene scene, float x, float z) {
        Entity zombie = scene.create("zombie");
        zombie.transform.position.set(x, 0, z);
        MobFoes.fill(zombie, "zombie");
        Foe foe = zombie.get(Foe.class);
        MobFoes.agile(foe, "zombie");
        return foe;
    }

    /** The first hero, with a helper that sees a rival at the other side of a chasm, and an enemy that has to come around a long wall. */
    private static Scene chasm(float rival) {
        Scene scene = new Scene();
        FreeLevels.wall(scene, 34, -1, 10, 56, 0, 42);
        FreeLevels.wall(scene, 34, -1, 47, 44, 0, 80);
        FreeLevels.wall(scene, 44, 0, 14, 45, 6, 42);
        Level.area(scene, 0, 45, 0, 45, 90, 90).height = 6;
        FreeLevels.put(scene, "start", 38, 0, 40, 0);
        TeamsTest.teams(scene, Goal.FALLS).points = 50;
        QuestTest.put(scene, 40, 40, new TeamPlace()).team = 1;
        QuestTest.put(scene, 40, rival, new TeamPlace()).team = 2;
        scene.create("ability").add(OwnAbilitiesTest.ability("Calls", GameAbility.Shape.AROUND, a -> {
            a.rest = 50;
            a.agile = true;
        }, OwnAbilitiesTest.effect(GameAbility.Does.CALL, e -> {
            e.calls = "zombie";
            e.howMany = 1;
            e.seconds = 60;
        })));
        HeroKind hero = scene.create("hero").add(new HeroKind());
        hero.name = "Tester";
        hero.first = "Calls";
        // As the helper, so that both share what is known of the ways.
        Foe foe = zombie(scene, 50, 40);
        Mobs.Size size = Mobs.size("zombie");
        foe.width = size.width();
        foe.height = size.height();
        foe.speed = 5;
        foe.damage = 0;
        return scene;
    }

    @Test
    void aHelperAfterARivalLeavesTheWayToItsHeroAsItWas() {
        for (float rival : new float[] {78, 48}) {
            TeamsTest.Match match = TeamsTest.Match.of(chasm(rival), 2);
            match.press(1, 0, 0, 0, CrystalDepthsGame.SPIN);
            match.press(1, 0, 0, 0, 0);
            assertTrue(match.game.entities().stream().anyMatch(e -> e.type().startsWith(Look.ALLY)));
            boolean came = false;
            for (int i = 0; i < 540 && !came; i++) {
                match.tick();
                EntityState foe = match.game.entities().stream().filter(e -> e.type().startsWith(Foe.TYPE)).findFirst().orElse(null);
                came = foe == null || foe.x() < 44 && foe.z() > 30;
            }
            assertTrue(came, "with the rival at " + rival + " it is still at " + match.game.entities());
        }
    }

    /** With teams nobody begins at the entrance. */
    @Test
    void theCheckLooksFromWhereTheTeamsBegin() {
        String stranded = "With what it can do, this enemy never gets to where the players come into its room: look at how high it jumps, how far it drops, what it climbs and what it does in water";
        for (boolean entrance : new boolean[] {true, false}) {
            Scene scene = TeamsTest.hall(Goal.FALLS, goal -> goal.points = 3);
            zombie(scene, 15, entrance ? 22 : 15);
            // Four walls around the entrance, or around the enemy, that is there then.
            for (int i = 0; i < 4; i++) FreeLevels.wall(scene, i == 1 ? 17 : 12, 0, i == 3 ? 17 : 12, i == 0 ? 13 : 18, 4, i == 2 ? 13 : 18);
            List<String> told = WayCheck.of(scene, Rooms.of(scene), List.of()).stream().map(problem -> problem.text()).toList();
            assertEquals(!entrance, told.contains(stranded), entrance + " " + told);
        }
    }
}
