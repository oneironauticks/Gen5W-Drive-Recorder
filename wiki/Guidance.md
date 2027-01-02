English | [한국어](길안내)

While the instrument cluster is guiding you, the Drive screen shows the same guidance in a box in the top left corner of the map. There is nothing to turn on.

![Guidance on the Drive screen](https://raw.githubusercontent.com/oneironauticks/Gen5W-Drive-Recorder/main/docs/pictures/guidance-en.png)

The road name and the numbers in the picture are only examples.

## What the box shows
- The next turn, how far it is, and the road name
- The lanes, with the ones to take highlighted. If such a lane has several arrows, the ones you don't follow are faint
- The turn after that, or the distance to the destination if there is none
- The arrival time, or the time left

The numbers and units are the ones sent to the cluster, and the app works nothing out itself. If no lanes or no arrival time were sent, that part is missing from the box.

## How far the turn after that is
The cluster is told what kind of turn follows the next one, but not how far it is. A guidance package can tell the app directly. The box then gets one more row when the two turns are no more than 500 m (0.3 miles) apart. The row shows the distance between them and the name of the second road. Below it are the distance to the destination and the arrival time.

![The box with the turn after the next one](https://raw.githubusercontent.com/oneironauticks/Gen5W-Drive-Recorder/main/docs/pictures/guidance-ahead-en.png)

The app finds such a package by itself, so there is nothing to set up. Without one, or when the turns are farther apart, the box looks like the first picture. No published package does this yet. If you make one, see [For package authors](#for-package-authors).

## Speed limit and cameras
On Korean firmware, the app also shows the speed limit and the camera ahead. They are below your speed, on the right side of the map. The stock map sends them to the cluster even when you have no route or your phone is guiding you.

![The speed limit and a camera](https://raw.githubusercontent.com/oneironauticks/Gen5W-Drive-Recorder/main/docs/pictures/speed-limit-en.png)

- The round sign is the speed limit of the road.
- The label below it is the kind of camera: "Speed camera", "Red light and speed" or "Red light camera". For any other kind it says "Camera".
- Your speed turns red when the stock map warns that you are too fast.
- You also see how far the camera is. On a test drive the distance first appeared about 200 m before a camera on a 30 km/h road, 400 m at 60 and 700 m at 100.
- "Avg. speed check" marks a stretch of road where your average speed is checked. You first see how far away it starts, and once you are in it, how much is left, such as "5.3 km left". If another camera comes up on the way, the app shows that one until you have passed it.

The app has picked up the limits, the cameras and the distances on a drive in Korea. Average-speed checks were added from the log of such a drive and haven't been tried in a car yet. On other firmware the app doesn't read any of this.

## Where the guidance comes from
The app reads the messages the car sends to the cluster, so it doesn't matter what is guiding you: the stock map, Android Auto, CarPlay or a turn-by-turn package for NEMESIS. If there is no guidance on the cluster, there is none in the app. In some cars, guidance from a phone reaches the cluster only with a turn-by-turn package.

Guidance from the stock map, Android Auto and CarPlay has been confirmed in a car.

## When the box closes
- When the guidance ends.
- After you have driven 3 km without a new message about the turn. Some packages stop without saying that the guidance is over. The box stays while the car stands still.
- In valet mode, until you turn valet mode off.

## If something is missing
- If the cluster shows guidance and the app doesn't, install the package again with NEMESIS. The app gets the permission to read these messages during installation.
- If only the arrow is missing, the car sent a picture number the app doesn't know. The app has all 121 turn pictures of the EV6's cluster, but other cars may use other numbers. You still see the distance and the road name.
- If there is no speed limit on Korean firmware, the stock map hasn't sent one for that road.

## What the app reads
- The messages are in the car's system log. The app asks for the lines of a single stock program, the one that sends them, and uses only the ones about the route and the speed limit.
- On Korean firmware, it also asks for the lines the stock map writes, to learn how far the camera is and whether it checks your average speed. It uses only the line about the camera and drops the others at once.
- Road names stay in memory while you are being guided. The app never saves them, writes them to a log or shares them, and it ignores the name of the destination.
- During guidance, while the app is on the screen, it also asks the running programs of the car whether they know the turns ahead. The question carries no data.
- The app sends nothing to the cluster.

## For package authors
Your package can tell the app about the turns ahead by answering a question. What it sends to the cluster stays the same.

1. While the cluster is guiding and the app is on the screen, the app sends the broadcast `com.oneironauticks.driverecorder.ASK_TURNS`. It does so at every new turn and every 5 seconds in between.
2. If your package is the one guiding right now and knows the turns ahead, answer with the broadcast `com.oneironauticks.driverecorder.TURNS`. If not, don't answer.

| Extra | Type | Content |
|---|---|---|
| `code` | `int[]` | The picture numbers of the turns, the same ones you pass to `updateTBTInfo`. The first one is the turn the cluster shows now |
| `meters` | `int[]` | How far each turn is from the one before it, in meters, or -1 if you don't know. The first number isn't used |
| `road` | `String[]` | The road each turn leads to, or an empty string. You can leave this extra out |

```java
context.registerReceiver(new BroadcastReceiver() {
    @Override public void onReceive(Context c, Intent question) {
        if (!guiding) return;
        c.sendBroadcast(new Intent("com.oneironauticks.driverecorder.TURNS").setPackage("com.oneironauticks.driverecorder")
                .putExtra("code", codes).putExtra("meters", meters).putExtra("road", roads));
    }
}, new IntentFilter("com.oneironauticks.driverecorder.ASK_TURNS"));
```

- All arrays need the same length.
- The app uses an answer only if its first picture is the one on the cluster.
- Send the turns even if they are far apart. The app decides whether to show the extra row.
- The app takes answers only from root and from programs that have the permission `android.permission.DEVICE_POWER`. Ordinary apps can't get it. The stock Android Auto, CarPlay and map apps have it, so a package that patches one of them can answer.
- Try to answer within 0.3 seconds, so that the box changes only once when a new turn comes.
