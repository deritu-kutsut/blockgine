# Trying Blockgine

For somebody who has never seen this project and wants to help. You need no knowledge of programming. Do only the sessions that you can: each one takes 10 to 15 minutes and stands on its own.

**What to tell** matters more than whether you liked it. Write down what you did, what you expected and what happened, also when you were only lost for a minute. Words such as "I did not understand" or "I stopped here" are worth more than a mark.

## Installing it

You need Minecraft Java Edition with its launcher, and three files. The person who asked you gives you the jar of Blockgine.

1. Start Minecraft 26.4.1 once from its launcher and close it.
2. Install [Fabric Loader](https://fabricmc.net/use/installer/) for Minecraft 26.4.1, version 0.20.0 or later. The launcher then has a profile with that name.
3. Download [Fabric API](https://modrinth.com/mod/fabric-api) for 26.4.1.
4. Put the jar of Fabric API and `blockgine-0.2.0.jar` in the folder `mods` of Minecraft. Make the folder if it is not there. On Windows it is `%AppData%\.minecraft\mods`, on macOS `~/Library/Application Support/minecraft/mods` and on Linux `~/.minecraft/mods`.
5. Start the Fabric profile and press `Blockgine` in the top right corner of the title screen.

The engine has its own menu, and never touches your worlds. All that it writes is in the folder `blockgine` next to `mods`. To take it out, delete the jar, and that folder if you do not want to keep what you made.

*To tell:* which of these steps made you stop or look for help? How long did it take until you saw the menu of the engine?

## The report

After each session open **Options** and press **Save a report**, then **Save the report**. It works in the menu and in the pause of a match, and it tells of the last match, so save it before you play another one.

It writes a text file in `blockgine/reports`. It has the versions, your system and graphics card, your options, how fast the last match was drawn and the last errors of the engine. It has no names of people, addresses, invitations or chat. It does have the names of your plugins, of the game and the level that you played and of what failed in them. Nothing is sent: read it and give it to the person who asked you, with your notes.

If Minecraft closes by itself there is no time for a report. Open it again, save one, and say what you were doing. Minecraft may also have left a file in its folder `crash-reports`: that one is not ours and can have the name of your user, so look at it before you give it to anybody.

## Session 1: the first level, alone

Do not read any guide before. In the menu press **New game**, then **Start**, choose a hero and play until you win, or for 15 minutes.

*To tell:*

- What was the first thing that you did not know how to do? What did you try?
- Where did you fall, and did you know what had hurt you?
- Was there a moment when you did not know where to go?
- Which texts could you not read, because of their size, their place or their words?
- Press Escape, then **Leave**, and then **Continue** in the menu. What was not as you left it?

## Session 2: making a level

Press **Scene editor** in the menu. The first time it offers its **First steps**: press **Start** and follow them to the end. They make a small game apart from the others.

*To tell:*

- At which step did you stop, and what were you looking for?
- Did a step say that it was done when it was not, or the other way round?
- After the last step, add something that nobody told you to add, and play it with **Play**. What did you want to do and could not?
- Close Minecraft without saving anything else and open it again. What is missing?

## Session 3: two computers in the same network

Two people, each with a computer, Minecraft and the same jar. Use different names of player.

1. One presses **Co-op** and then **Host co-op**. If Windows asks whether Java may use the network, allow it for private networks.
2. In the match, that one presses Escape and **Copy invitation**, and sends the line to the other by a private message. It opens the match to whoever has it.
3. The other presses **Co-op**, pastes the line and presses **Join**.

If it does not work, write down the exact message. The usual reason is the firewall of the computer that hosts: it has to let Java receive TCP port 25580. The network of a hotel or a school often keeps computers apart, and there it cannot work.

Play for ten minutes. Hold `G` to see the players and how many milliseconds a message takes. Raise a fallen companion by holding `E` beside them, mark something with `R`, and write with `T`.

*To tell:*

- Did one of you see something in another place, or later, than the other did? What was it: an enemy, a platform, a blow?
- Did your hero jump back to where it had been?
- The guest turns the network of their computer off for ten seconds and on again. What did each of you see?
- Both of you save a report.

## Session 4: two computers in different homes

As session 3, with two things more for the one who hosts:

1. In the page of your router, send TCP port 25580 to your computer. Close it again when you finish.
2. In the invitation, change what is before the `:` to the public address of your home, which your router or a page that says it can tell you. What is after the `/` stays as it is.

It cannot work when the provider shares one public address among several homes. If the router shows another address than those pages, that is the reason. [Playing in co-op](CO-OP.md) says more.

*To tell:* the same as in session 3, and which of these two things you needed help with.

## Session 5: a gamepad

Connect it before you open the engine, and leave the mouse alone from the menu to the end of the first room. Then unplug it in the middle of a fight and connect it again. **Controls**, in **Options**, has what each button does. The scene editor needs a mouse.

*To tell:*

- The brand and model, and whether it goes by cable or without.
- Do the texts name the buttons as they are written on yours?
- Which button did something else than you expected?
- In which window could you not get to something, or not see what was chosen?
- Does the hero walk or aim by itself when you let go of the sticks?

## Session 6: your graphics card

Most useful with a card of AMD or Intel, or one that is part of the processor. Play the first two rooms twice, once with each graphics API: the menu of Minecraft, Options, Video Settings, Graphics API. Minecraft has to be started again after changing it. Save a report each time.

*To tell:*

- Is there anything black, flickering, full of holes or of a strange colour? A picture of the screen (F2) helps.
- Do the two look different? Where?
- When did the picture stop for a moment: when a door opened, when an enemy appeared, at the beginning?

## Session 7: ray tracing

Needs Vulkan and a card such as NVIDIA RTX, AMD RX 6000 or Intel Arc, or later. In **Options** press **Ray tracing: Off**, which turns it on. If that line cannot be pressed, it says why: write it down, and you have finished.

Play the first two rooms on each of the three qualities, and save a report after each one.

*To tell:*

- On which quality would you go on playing, and why not on the others?
- Where is there grain, a trail behind what moves, or a shadow that does not belong to anything?
- Did it go back to the normal light by itself? What were you doing?

## Session 8: your language

For native speakers of Spanish, French, German, Brazilian Portuguese, Japanese or Simplified Chinese. No native speaker has read these texts yet.

Change **Language** in **Options** and go through the menu, the options, a match with its bag (`I`) and the scene editor. If a text is wrong, look for it in one of these files, where `<code>` is `es`, `fr`, `de`, `pt_br`, `ja` or `zh_cn`:

- The game and its menu: `demo-crystal-depths/src/main/resources/crystal-depths/lang/<code>.json`
- The editor: `engine-core/src/main/resources/blockgine/lang/<code>.json`
- The adventure: `demo-crystal-depths/src/main/resources/crystal-depths/story/bell/lang/<code>.json`

You can try a correction of the first two without building anything: write only the texts that change in `blockgine/lang/<code>.json` of your Minecraft folder, such as `{"Leave": "Salir"}`, and start Minecraft again. [Translating](TRANSLATING.md) explains the texts that need context.

*To tell:*

- Which texts would nobody say like that, or belong to another part of the game?
- Which one did you only understand after thinking of the English?
- Where is a text cut, or so small that it is hard to read?
- Is the same thing called two ways?

## Session 9: sounds

With headphones if you can. Play two rooms, fight, open the bag, buy something and walk away from an enemy.

*To tell:*

- What makes no sound and should? What sounds and you do not know why?
- Which one is too loud next to the others, or tires you after some minutes?
- With your eyes closed, can you tell on which side an enemy is?
- In **Options**, **Sounds**, lower each volume alone. Which one lowers something that you did not expect?

## What to send

1. Your notes, with the number of the session.
2. The reports, one for each match that you write about.
3. Pictures of the screen, if there is something to see. In co-op, look first whether they show names, the chat or an invitation.
