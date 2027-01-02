English | [한국어](기록과-전비)

With Auto start on, a recording starts when you shift out of P and ends when you turn the car off.

- You can press "End recording" at any time. The next recording starts when you shift out of P again.
- With Auto start off, press "Start recording" yourself. The recording still ends when you turn the car off.
- A drive shorter than 300 m isn't saved unless you started or ended the recording by hand.
- Time in P doesn't count as driving time.

## Include idling
This switch on the Drive screen decides what happens while the car stands in P. It is on by default.

| Include idling | The recording ends | Energy used in P |
|---|---|---|
| On | When you turn the car off, however long you wait in P | Counts toward the efficiency, including what was used before you set off |
| Off | After 10 minutes in P. If you turn the car on again within 10 minutes, the same recording carries on | Doesn't count |

Leave it on if you want the efficiency to match the instrument cluster, which also counts idling. You can change the switch during a drive, and the efficiency is then worked out again for the whole drive.

## How efficiency is counted
To match the instrument cluster, the app divides the distance by the energy that has left the battery. Energy recovered by braking is subtracted, and charging isn't counted. Like the cluster, the app starts counting when you turn the car on, so energy used to warm up the car before that is left out.

During a recording, the app reads the battery's voltage and current from the values the stock system passes around in the head unit, and adds up the energy from them.

- It only listens. It sends nothing to the car and changes no stock files.
- If the head unit gets so busy that the app can't keep up, the app stops listening so the stock system doesn't have to wait for it. It tries again a minute later, and listens at most three times in one drive.
- It listens only on the firmware listed under [Tested head units](../#tested-head-units).

When it can't listen, the app uses what the car reports for the motors, climate, electronics and battery care. Added up, those figures are slightly different from what leaves the battery. So the app adds 5% of the energy the motors use for driving and 4.5 Wh for every minute out of P, and takes 14% off the electronics. These corrections come from three city drives, so on other roads the number can be a few percent off.

While you drive, the number can differ slightly from the one on the instrument cluster. The next time you turn the car on, the cluster sends its final number for the last drive, and the recording takes it over. If the app couldn't listen on that drive, it also uses the difference to correct the 5% for the next one.

In History, the title above the efficiency tells you which one you are looking at:

- "From cluster" is the final number from the instrument cluster.
- "From app" is the number the app worked out itself.

A drive keeps the app's number in these cases:

- Include idling was off.
- The recording covers only part of the time the car was on, for example because you ended it by hand and drove on.
- The drive was shorter than 300 m.
- The cluster's number is less than half or more than twice the app's. It probably belongs to another drive then.
- The drive was recorded with a version before 1.0.5.

If you turn the car off only briefly, the cluster may go on counting as if it were one drive. The app saves two drives and gives both the same number once the cluster has finished.

## Units
The app uses the efficiency unit that is set in the car.

| Unit in the car | Distance and speed | Altitude and map scale |
|---|---|---|
| km/kWh or kWh/100km | km, km/h | m, km |
| mi/kWh | mi, mph | ft, mi |

- When you change the unit in the car, the app follows within a few seconds. Past drives, the efficiency trend and shared photos change too.
- The color of the route changes every 30 km/h, or every 20 mph. From slow to fast it is violet, blue, green, yellow and red.
- GPX files always use meters.

Only km/kWh has been tested in a car so far.

## Efficiency trend
"Week", "Month" and "Year" show the last 7 days, 30 days or 12 months next to the same length of time before that. The average is the total distance divided by the total energy, so a long drive counts for more than a short one. If you delete a drive, it also disappears from the trend.

## Your route on the roads
GPS is off by a few meters, and so is the map. The app uses your position, your direction and the distance driven to work out which road you are on, and draws your position and your route on that road. After a drive, it checks the whole route once more, now that it knows where you went. A drive recorded with an older version is checked the first time you open it.

- Where the map has no road, such as in a parking lot, the route stays where GPS measured it. The same goes for places whose [map](Maps) isn't in the car.
- Only the line on the screen and in shared photos is moved. The recorded positions, the distance, the efficiency and GPX files stay as measured.
- Where two roads run side by side, the app can pick the wrong one.
- At a scale of 100 m or closer, roads are drawn about as wide as they are. The map doesn't say how wide each road is, so the app uses a typical width for each type of road.

## Tunnels
When GPS drops out, the app works out your position from the car's speed, and the screen says "No GPS, estimating position". If the tunnel is on a [map](Maps) stored in the car, the route follows the tunnel's road. Once GPS is back, the app corrects the part it estimated.

## When the storage is full
The screen says "Storage full, not saving". The recording goes on in memory, which holds more than 600 km, and is saved once there is room. Free up space on `/data`, for example by [moving a map](Maps#move-a-map) to `/oem_data` or deleting one. If the head unit restarts before that, the part that wasn't saved is lost.

## Share a drive
1. Turn on the car's hotspot and connect your phone to it.
2. Open the drive in History and press the share button at the top.
3. Choose "Photo" or "GPX".
4. Scan the QR code with the phone's camera.

- The link works only on the car's hotspot and closes after 5 minutes.
- "Hide 500 m around start and end" leaves out every part of the route within 500 m of the start and the end, even where you pass them again on the way. With mi/kWh, the button says 1640 ft.
- You can't share in valet mode.
