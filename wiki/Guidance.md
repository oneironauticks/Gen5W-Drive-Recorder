English | [한국어](길안내)

While the instrument cluster is guiding you, the Drive screen shows the same guidance in a box on the left side of the map. There is nothing to turn on.

![Guidance on the Drive screen](https://raw.githubusercontent.com/oneironauticks/Gen5W-Drive-Recorder/main/docs/pictures/guidance-en.png)

The road name and the numbers in the picture are only examples.

## What the box shows
- The next turn, how far it is, and the road name
- The lanes, with the ones to take highlighted
- The turn after that, or the distance to the destination if there is none
- The arrival time, or the time left

The numbers and units are the ones sent to the cluster, and the app works nothing out itself. If no lanes or no arrival time were sent, that part is missing from the box.

## Where the guidance comes from
The app reads the messages the car sends to the cluster, so it doesn't matter what is guiding you: the stock map, Android Auto, CarPlay or a turn-by-turn package for NEMESIS. If there is no guidance on the cluster, there is none in the app. In some cars, guidance from a phone reaches the cluster only with a turn-by-turn package.

So far this has been tested only with recorded messages. It hasn't been tried in a car yet.

## When the box closes
- When the guidance ends.
- After you have driven 3 km without a new message about the turn. Some packages stop without saying that the guidance is over. The box stays while the car stands still.
- In valet mode, until you turn valet mode off.

## If something is missing
- If the cluster shows guidance and the app doesn't, install the package again with NEMESIS. The app gets the permission to read these messages during installation.
- If only the arrow is missing, the app doesn't know that picture yet. You still see the distance and the road name.

## What the app reads
- The messages are in the car's system log. The app asks for the lines of a single stock program, the one that sends them, and uses only the ones about the route.
- Road names stay in memory while you are being guided. The app never saves them, writes them to a log or shares them, and it ignores the name of the destination.
- The app sends nothing to the cluster.
