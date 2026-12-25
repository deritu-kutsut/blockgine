import fs from 'node:fs';
// Writes the Lienzo UI designs of the demo: node tools/make_ui.mjs
// Places are in pixels of Minecraft on a screen of 428 x 240, and the designs have three units for each one. They grow with the size of the interface
// that the player chose in Minecraft, so everything has to fit in 320 x 240, the smallest screen that its own windows are made for.
const dir=new URL('../demo-crystal-depths/src/main/resources/crystal-depths/ui/',import.meta.url),PIXEL=3,W=428,H=240,MIDDLE=W/2;
// "q" is a quarter of the height, from where Minecraft counts the buttons of its title, its pause and its death.
const A={tl:[[0,1],[0,1]],tr:[[1,1],[1,1]],bl:[[0,0],[0,0]],br:[[1,0],[1,0]],t:[[.5,1],[.5,1]],b:[[.5,0],[.5,0]],c:[[.5,.5],[.5,.5]],q:[[.5,.75],[.5,.75]],fill:[[0,0],[1,1]]};
// The colours of Minecraft, as in GuiColors.java. Those of the boxes are only seen without its pictures.
const NONE=[0,0,0,0],BLACK=[0,0,0,255],WHITE=[255,255,255,255],GRAY=[170,170,170,255],YELLOW=[255,255,85,255],GREEN=[128,255,32,255],RED=[255,85,85,255],PURPLE=[170,0,170,255],LABEL=[64,64,64,255],PINK=[255,85,255,255],
SHADE=[16,16,16,192],BUTTON=[111,111,111,255],POPUP=[48,48,48,255],EDGE=[85,85,85,255];
function design(title){const els=[];let id=0;
const add=(name,kind,parent,anchor,x,y,w,h,o={},t)=>{const [mn,mx]=A[anchor];const e={id:++id,name,kind,x:x*PIXEL,y:y*PIXEL,w:w*PIXEL,h:h*PIXEL,parent:parent||null,anchor_min:mn,anchor_max:mx,pivot:[.5,.5],fill:NONE,text:'',text_color:WHITE,...o};if(t)e.targets={blockgine:t};els.push(e);return id;};
// Letters of one size: "big" is how many pixels of Minecraft each one of theirs takes. With several "lines" a long text is cut into them.
const text=(name,parent,anchor,x,y,w,big,color,shown,t={},align=1,lines=1)=>add(name,'Text',parent,anchor,x,y,w,lines>1?9*big*lines:8*big,{align,font_size:10*PIXEL*big,text:shown,text_color:color},{text:shown,...t});
const button=(name,parent,anchor,x,y,w,shown,action,t={})=>add(name,'Button',parent,anchor,x,y,w,20,{fill:BUTTON,stroke:BLACK,stroke_w:PIXEL,font_size:10*PIXEL,text:shown},{look:'gui:widget/button',text:shown,action,...t});
// One that cannot be pressed now, in the place of the one that can.
const off=(name,parent,anchor,x,y,w,shown,visible)=>add(name,'Panel',parent,anchor,x,y,w,20,{fill:POPUP,stroke:BLACK,stroke_w:PIXEL,font_size:10*PIXEL,text:shown,text_color:GRAY},{look:'gui:widget/button_disabled',text:shown,visible});
const panel=(name,parent,anchor,x,y,w,h,look,t={})=>add(name,'Panel',parent,anchor,x,y,w,h,{fill:NONE},{look,...t});
const bar=(name,parent,anchor,x,y,w,h,look,fill,back,bind,t={})=>add(name,'Slider',parent,anchor,x,y,w,h,{fill,fill2:back,value:1},{look,bind,...t});
const icon=(name,parent,anchor,x,y,size,item,t={})=>panel(name,parent,anchor,x,y,size,size,item.includes(':')?item:'item:'+item,t);
const group=(name,visible)=>add(name,'Empty',0,'fill',0,0,W,H,{},{visible});
return{add,text,button,off,panel,bar,icon,group,save:f=>fs.writeFileSync(new URL(f,dir),JSON.stringify({title,width:W*PIXEL,height:H*PIXEL,canvas_match:.5,background:NONE,targets:{blockgine:{pixel:PIXEL}},elements:els},null,1))};}
// The key that the player has now goes in the braces.
const CONTROLS=['{key.attack}  Use item','{key.spin}  {ability.first}','{key.dodge}  Dodge','{key.potion}  Potion','{key.interact}  Open','{key.bag}  Bag'];
// The same options from the menu and from the pause. A card without ray tracing says so instead of offering it.
function options(d,visible){const {text,button,off,panel,bar,group}=d,o=group('Options',visible);
panel('Options shade',o,'fill',0,0,W,H,'shade:menu');
text('Options title',o,'t',60,20,308,1,WHITE,'Options');
bar('Sound',o,'q',60,72,150,20,'gui:widget/slider',BUTTON,POPUP,'sound.level',{action:'sound'});
text('Sound text',o,'q',64,78,142,1,WHITE,'{sound.text}');
button('Language',o,'q',218,72,150,'{language.label}','language');
button('Rays on',o,'q',60,96,150,'Ray tracing: On','rays',{visible:'rays.on'});
button('Ray quality',o,'q',218,96,150,'{rays.quality}','ray quality',{visible:'rays.on'});
button('Rays off',o,'q',60,96,308,'Ray tracing: Off','rays',{visible:'rays.off'});
button('Rays failed',o,'q',60,96,308,'Ray tracing failed. Try again','rays',{visible:'rays.failed'});
off('Rays missing',o,'q',60,96,308,'{rays.why}','rays.missing');
[['Controls','controls'],['Sounds','sounds'],['Accessibility','accessibility']].forEach(([s,a],i)=>button('Options '+a,o,'q',60+i*104,120,100,s,a));
button('Options report',o,'q',114,144,200,'Save a report','report');
button('Options done',o,'q',114,168,200,'Done','options back');}
// Victory and defeat are in the HUD, where a game can change them, and in the windows of the engine, for a HUD that leaves them out.
// A victory is a challenge of the advancements of Minecraft, and a defeat is its death.
function ends(d,won,lost){const {text,button,panel,icon,group}=d;
let o=group('Victory',won);
panel('Victory shade',o,'fill',0,0,W,H,'shade:window');
icon('Victory frame',o,'q',201,32,26,'gui:advancements/challenge_frame_obtained');
icon('Victory gem',o,'q',206,37,16,'amethyst_cluster');
text('Victory title',o,'q',54,66,320,2,PINK,'{victory.title}');
text('Victory text',o,'q',54,90,320,1,WHITE,'{victory.text}');
text('Run text',o,'q',54,104,320,1,GRAY,'{run.text}');
button('Victory Next depth',o,'q',114,132,200,'{next.text}','next',{visible:'game.next'});
button('Victory Leave',o,'q',114,156,200,'Leave','leave');
o=group('Defeat',lost);
panel('Defeat shade',o,'fill',0,0,W,H,'shade:death');
text('Defeat title',o,'q',54,60,320,2,WHITE,'Defeat');
text('Defeat text',o,'q',54,85,320,1,WHITE,'{lost.text}');
button('Defeat Try again',o,'q',114,132,200,'Try again','retry',{visible:'game.retry'});
button('Defeat Leave',o,'q',114,156,200,'Leave','leave');
// Offered and never done by itself.
button('Defeat easier',o,'q',114,108,200,'{easier.text}','retry easier',{visible:'lost.easier'});}
{const d=design('HUD'),{add,text,panel,bar,icon,group}=d;
let p=add('Vitals','Empty',0,'b',123,191,81,19);
// Everything over the slots at hand is where Minecraft has it: the mana is the experience, and the purse takes the place of the hunger.
bar('Armor',p,'t',123,191,81,9,'gui:hud/armor',GRAY,BLACK,'player.armorBar',{visible:'player.armored'});
bar('Health bar',p,'b',123,201,81,9,'gui:hud/heart',RED,BLACK,'player.health');
bar('Mana bar',0,'b',123,211,182,5,'gui:hud/experience_bar',GREEN,BLACK,'player.mana');
text('Mana text',0,'b',204,205,20,1,GREEN,'{player.manaText}',{look:'text:outline'});
p=add('Purse','Empty',0,'b',224,194,81,16);
icon('Coins icon',p,'tl',224,194,16,'gold_nugget');
text('Coins',p,'tl',241,199,29,1,WHITE,'{player.coins}',{},0);
icon('Potions icon',p,'tl',271,194,16,'potion');
text('Potions',p,'tl',288,199,17,1,WHITE,'{player.potions}',{},0);
bar('Dodge bar',0,'b',311,220,18,18,'gui:hud/hotbar_attack_indicator',WHITE,EDGE,'player.dodge');
text('Objective',0,'b',64,169,300,1,WHITE,'{game.objective}');
text('Hint',0,'b',64,156,300,1,WHITE,'{hint.text}',{visible:'chest.near',look:'text:caption'});
p=add('Boss','Empty',0,'t',123,3,182,14,{},{visible:'boss.visible'});
text('Boss name',p,'t',123,3,182,1,WHITE,'{boss.name}');
bar('Boss bar',p,'t',123,12,182,5,'gui:boss_bar/purple',PURPLE,BLACK,'boss.health');
// The name of a level may be long. Under a boss, whose bar takes the top, it goes in two lines below the rest.
text('Depth',0,'tl',2,2,228,1,WHITE,'{game.depth}',{visible:'boss.away'},0);
text('Depth under a boss',0,'tl',2,52,106,1,WHITE,'{game.depth}',{visible:'boss.visible'},0,2);
text('Lives',0,'tl',2,12,84,1,RED,'{lives.text}',{visible:'lives.visible'},0);
text('Net',0,'tl',2,22,158,1,GRAY,'{net.status}',{},0);
text('Level',0,'tl',2,32,84,1,GREEN,'{growth.level}',{visible:'growth.on'},0);
bar('Experience bar',0,'tl',2,42,60,5,'gui:boss_bar/green',GREEN,BLACK,'growth.part',{visible:'growth.on'});
text('Message',0,'t',114,34,200,1,WHITE,'{message.text}',{visible:'message.visible',look:'gui:popup/background'},1,6);
// The engine draws the slots at hand in here, and the name of the item that was just chosen.
add('Hotbar','Empty',0,'b',123,218,182,22);
// And what this hero can do, when it is more than the turn of always.
add('Abilities','Empty',0,'b',69,215,52,24);
add('Item name','Empty',0,'b',123,180,182,10);
p=panel('Skills',0,'tr',306,88,120,68,'gui:toast/tutorial',{visible:'tips.visible'});
CONTROLS.forEach((s,i)=>text('Skill '+(i+1),p,'tl',312,93+i*10,108,1,LABEL,s,{},0));
text('Intro',0,'c',60,80,308,4,WHITE,'{game.depth}',{fade:'game.intro',visible:'depth.short'});
text('Intro long',0,'c',60,94,308,2,WHITE,'{game.depth}',{fade:'game.intro',visible:'depth.long'});
text('Intro theme',0,'c',60,118,308,2,WHITE,'{game.theme}',{fade:'game.intro'});
p=group('Fallen','player.fallen');
panel('Fallen shade',p,'fill',0,0,W,H,'shade:death');
text('Fallen title',p,'q',54,60,320,2,WHITE,'You fell');
text('Fallen text',p,'q',54,85,320,1,WHITE,'Back in {player.respawn}');
text('Fallen help',p,'q',54,97,320,1,GRAY,'{fallen.help}');
ends(d,'game.won','game.lost');
d.save('hud.editorgui.json');}
// Over the HUD and the title of any game, so that pausing, leaving and going back always work.
{const d=design('Windows'),{add,text,button,off,panel,group}=d;
// The game of a plugin has no HUD of the engine to say this.
text('Match status',0,'br',290,230,136,1,GRAY,'{net.status}',{visible:'plugged.on'},2);
let o=group('Pause','menu.paused');
panel('Pause shade',o,'fill',0,0,W,H,'shade:menu');
text('Pause title',o,'q',54,40,320,1,WHITE,'Paused');
text('Pause text',o,'q',54,54,320,1,GRAY,'{pause.text}');
button('Pause Resume',o,'q',112,76,204,'Resume','resume',{visible:'boon.none'});
// Without a key of its own on a gamepad.
button('Pause Resume short',o,'q',112,76,98,'Resume','resume',{visible:'boon.any'});
button('Pause improve',o,'q',218,76,98,'Improvements','improve',{visible:'boon.any'});
// The first ones as in Minecraft. The game of a plugin has none of them.
button('Pause advancements',o,'q',112,100,98,'Advancements','advancements',{visible:'feats.on'});
button('Pause statistics',o,'q',218,100,98,'Statistics','statistics',{visible:'feats.on'});
button('Pause options',o,'q',112,124,98,'Options','options',{visible:'collection.on'});
button('Pause collection',o,'q',218,124,98,'Collection','collection',{visible:'collection.on'});
// A game may have no advancements or no collection.
button('Pause statistics wide',o,'q',112,100,204,'Statistics','statistics',{visible:'feats.off'});
button('Pause options wide',o,'q',112,124,204,'Options','options',{visible:'collection.off'});
button('Plugin options',o,'q',112,100,204,'Options','options',{visible:'plugged.on'});
button('Pause difficulty',o,'q',112,148,204,'{difficulty.text}','difficulty',{visible:'difficulty.free'});
// Of the host, or of whoever made the game.
off('Pause difficulty off',o,'q',112,148,204,'{difficulty.text}','difficulty.set');
button('Pause Leave',o,'q',112,172,204,'Leave','leave',{visible:'tasks.none'});
button('Pause tasks',o,'q',112,172,98,'Tasks','tasks',{visible:'tasks.any'});
button('Pause Leave short',o,'q',218,172,98,'Leave','leave',{visible:'tasks.any'});
button('Plugin leave',o,'q',112,124,204,'Leave','leave',{visible:'plugged.on'});
button('Pause invite',o,'q',112,196,204,'{invite.copy}','invite copy',{visible:'invite.open'});
text('Pause invitation',o,'q',54,220,320,1,GRAY,'{invite.text}',{visible:'invite.open',look:'text:caption'});
text('Pause seed',o,'q',54,65,320,1,GRAY,'{run.seed}',{visible:'run.seeded'});
text('Pause message',o,'t',64,4,300,1,WHITE,'{menu.message}',{visible:'pause.said',look:'gui:popup/background'},1,6);
options(d,'pause.options');
ends(d,'window.won','window.lost');
o=group('Lost','net.closed');
panel('Lost shade',o,'fill',0,0,W,H,'shade:menu');
text('Lost title',o,'q',54,70,320,1,GRAY,'Disconnected');
text('Lost text',o,'q',54,88,320,1,WHITE,'{net.reason}',{},1,3);
button('Lost Reconnect',o,'q',114,132,200,'Reconnect','reconnect');
button('Lost Leave',o,'q',114,156,200,'Leave','leave');
button('Title back',0,'bl',4,216,98,'Back','back',{visible:'title.back'});
// What the hero is and gets better at. The engine draws the lists over them, as those of the menu.
text('Boon hint',0,'t',114,20,200,1,YELLOW,'{boon.hint}',{visible:'boon.waiting',look:'text:caption'});
text('Stuck hint',0,'t',64,32,300,1,YELLOW,'{stuck.text}',{visible:'stuck.offered',look:'text:caption'});
o=group('Hero window','hero.choosing');
panel('Hero shade',o,'fill',0,0,W,H,'shade:window');
text('Hero title',o,'t',60,4,308,1,WHITE,'Choose your hero');
text('Hero others',o,'t',60,15,308,1,GRAY,'{hero.others}');
add('Hero list','Empty',o,'fill',0,28,W,H-28-103);
text('Hero text',o,'b',24,140,380,1,YELLOW,'{hero.text}',{look:'text:fit'},1,2);
text('Hero first',o,'b',24,159,380,1,WHITE,'{hero.first}',{look:'text:fit'},1,3);
text('Hero second',o,'b',24,187,380,1,WHITE,'{hero.second}',{look:'text:fit'},1,3);
button('Hero take',o,'b',114,216,200,'Start','hero take');
o=group('Boon window','boon.choosing');
panel('Boon shade',o,'fill',0,0,W,H,'shade:window');
text('Boon title',o,'c',60,30,308,1,WHITE,'Choose an improvement');
text('Boon left',o,'c',60,42,308,1,GRAY,'{boon.left}');
add('Boon list','Empty',o,'c',0,58,W,116);
button('Boon take',o,'c',60,182,152,'Take it','hero take');
button('Boon later',o,'c',216,182,152,'Not now','boon later');
text('Title message',0,'t',64,4,300,1,WHITE,'{menu.message}',{visible:'title.message',look:'gui:popup/background'},1,6);
d.save('windows.editorgui.json');}
{const d=design('Title'),{text,button,off}=d;
text('Name',0,'t',64,24,300,6,WHITE,'{game.title}',{look:'block:amethyst_block'});
text('Level',0,'q',64,82,300,1,YELLOW,'{level.name}');
text('Level info',0,'q',64,93,300,1,GRAY,'{level.info}');
[['Play','play','{title.play}'],['Difficulty','difficulty','{difficulty.text}',{visible:'difficulty.free'}],['Levels','levels','Levels'],['Back','back','Back']].forEach(([s,a,t,o],i)=>button(s,0,'q',114,108+i*24,200,t,a,o));
off('Difficulty off',0,'q',114,132,200,'{difficulty.text}','difficulty.fixed');
d.save('title.editorgui.json');}
{const d=design('Menu'),{add,text,button,off,panel,icon,group}=d;
const main=group('Main','menu.main');
text('Title',main,'t',64,24,300,6,WHITE,'{menu.title}',{look:'block:amethyst_block'});
text('Subtitle',main,'t',287,65,100,1,YELLOW,'Made with Blockgine!',{look:'text:splash'});
button('New game',main,'q',114,96,200,'New game','new game',{visible:'save.none'});
button('Continue',main,'q',114,96,98,'Continue','continue',{visible:'save.exists'});
button('New game again',main,'q',216,96,98,'New game','new game',{visible:'save.exists'});
button('Story',main,'q',114,120,98,'Adventure','story',{tip:'A story in four levels, made with the scene editor'});
button('Co-op',main,'q',216,120,98,'Co-op','coop');
button('My games',main,'q',114,144,98,'My games','games');
button('Scene editor',main,'q',216,144,98,'Scene editor','editor');
// Small ones with only a picture, which say what they are when the pointer is on them.
const small=(name,x,look,tip,action,t={})=>{button(name,main,'q',x,168,20,'',action,{tip,...t});icon(name+' icon',main,'q',x+2,170,16,look,t);};
small('Collection',156,'knowledge_book','Collection','collection');
small('Advancements',180,'nether_star','Advancements','advancements');
small('Statistics',204,'writable_book','Statistics','statistics');
small('Plugins',228,'redstone','{plugins.text}','plugins');
icon('Plugins new',main,'q',243,165,8,'gui:icon/unseen_notification',{visible:'plugins.new'});
small('Language',252,'gui:icon/language','{language.name}','language');
small('Plugin games',276,'jukebox','Plugin games','plugged',{visible:'plugged.some'});
button('Options button',main,'q',114,192,98,'Options','options');
button('Back to Minecraft',main,'q',216,192,98,'Back to Minecraft','exit');
text('Version',main,'bl',2,230,150,1,WHITE,'{app.version}',{},0);
// The lists are like the one of the worlds: the engine draws what is in them, over the buttons.
const list=(name,visible,title,rows,hint)=>{const o=group(name,visible);
panel(name+' shade',o,'fill',0,0,W,H,'shade:menu');
text(name+' title',o,'t',60,hint?7:13,308,1,WHITE,title);
if(hint)text(name+' hint',o,'t',60,20,308,1,GRAY,hint);
add(name+' list','Empty',o,'fill',0,33,W,H-33-13-24*rows);
return{o,row:(row,all)=>{const w=(308-4*(all.length-1))/all.length;all.forEach(([n,s,a,on,not],i)=>{const x=60+i*(w+4),y=H-4-24*(rows-row);
if(a)button(n,o,'b',x,y,w,s,a,on?{visible:on}:{});else add(n,'Empty',o,'b',x,y,w,20);
if(not)off(n+' off',o,'b',x,y,w,s,not);});}};};
{const {row}=list('Levels','menu.levels','{levels.title}',3,'{levels.hint}');
row(0,[['Level difficulty','{difficulty.text}','difficulty','difficulty.free','difficulty.fixed']]);
row(1,[['Level continue','Continue','level continue','level.saved','level.unsaved'],['Level play','Play from the start','level play']]);
row(2,[['Level host','Host co-op','level host','level.mine'],['Levels back','Back','levels back','level.mine']]);
row(2,[['Story host','Host co-op','level host','level.story'],['Story copy','Edit a copy','level copy','level.story'],['Story back','Back','levels back','level.story']]);}
{const {row}=list('Games','menu.games','My games',3,'Drop a .mygame file on the window to install it');
row(0,[['Game levels','{mine.open}','game open'],['Game edit','Scene editor','editor'],['Game translate','Translate','game translate']]);
row(1,[['Game create','Create a game','game create'],['Game look','Own look','game look'],['Game rename','Rename','game rename']]);
row(2,[['Game share','Share','game share'],['Game delete','Delete','game delete','mine.extra','mine.first'],['Games back','Back','games back']]);}
{const o=group('Name of a game','menu.naming');
panel('Naming shade',o,'fill',0,0,W,H,'shade:menu');
text('Naming title',o,'t',60,20,308,1,WHITE,'Rename');
text('Naming text',o,'q',114,64,200,1,GRAY,'Name of the game',{},0);
add('Game name slot','Empty',o,'q',114,76,200,20);
button('Game name save',o,'q',114,132,200,'Save name','game name save');
button('Game name cancel',o,'q',114,156,200,'Cancel','game name cancel');}
{const {row}=list('Plugged','menu.plugged','Plugin games',2);
row(0,[['Address in the list','',''],['Plugged join','Join','plugged join']]);
row(1,[['Plugged play','Play alone','plugged play'],['Plugged host','Open to others','plugged host'],['Plugged back','Back','plugged back']]);}
{const o=group('Plugins window','menu.plugins');
panel('Plugins shade',o,'fill',0,0,W,H,'shade:menu');
text('Plugins title',o,'t',60,13,308,1,WHITE,'Plugins');
add('Plugins list','Empty',o,'fill',0,33,W,86);
text('Plugin asks',o,'b',60,121,308,1,WHITE,'{plugin.wants}',{},1,6);
text('Plugin warning',o,'b',60,175,308,1,RED,'{plugin.warning}',{visible:'plugin.free'},1,4);
text('Plugin limits',o,'b',60,175,308,1,GREEN,'{plugin.limits}',{visible:'plugin.contained'},1,4);
button('Plugin accept',o,'b',60,212,152,'Accept','plugin accept',{visible:'plugin.accept'});
button('Plugin off',o,'b',60,212,152,'Turn off','plugin off',{visible:'plugin.off'});
off('Plugin accept off',o,'b',60,212,152,'Accept','plugin.none');
button('Plugins back',o,'b',216,212,152,'Back','plugins back');}
{const o=group('New game window','menu.new');
panel('New shade',o,'fill',0,0,W,H,'shade:menu');
text('New title',o,'t',60,20,308,1,WHITE,'New game');
text('Seed text',o,'q',114,64,200,1,GRAY,'Seed for the dungeons',{},0);
add('Seed slot','Empty',o,'q',114,76,200,20);
text('Seed hint',o,'q',114,100,200,1,GRAY,'Leave blank for a random seed',{},0);
button('New begin',o,'q',114,116,200,'Start','new');
button('New today',o,'q',114,140,200,'Dungeon of the day','today');
button('New difficulty',o,'q',114,164,200,'{difficulty.text}','difficulty');
button('New back',o,'q',114,192,200,'Back','new game back');}
{const o=group('Co-op window','menu.coop');
panel('Co-op shade',o,'fill',0,0,W,H,'shade:menu');
text('Co-op title',o,'t',60,20,308,1,WHITE,'Co-op');
button('Host co-op',o,'q',114,60,200,'Host co-op','host');
button('New invitation',o,'q',114,84,200,'New invitation','invite new');
text('Address text',o,'q',114,114,200,1,GRAY,'Invitation of the host',{},0);
add('Address slot','Empty',o,'q',114,126,200,20);
button('Join',o,'q',114,150,200,'Join','join');
button('Co-op back',o,'q',114,178,200,'Back','coop back');}
options(d,'menu.options');
text('Message',0,'t',64,4,300,1,WHITE,'{menu.message}',{visible:'menu.said',look:'gui:popup/background'},1,6);
d.save('menu.editorgui.json');}
