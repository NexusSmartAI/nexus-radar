# Model card: Nexus Radar detector {{version}}

Date: {{date}}. A small detection model (YOLOX-Nano, input 416x416, run with ncnn) for the camera hints of Nexus Radar.

**It misses things.** It gives extra hints and never means that the way is clear or safe. Do not use it to control a vehicle.

## Classes
{{classes}}

Three-wheelers are trained as cars.

## Training
- Start weights: {{start_weights}}
- Pictures: {{training_data}}
- Private data: {{consent}}. The pictures are not published.
- Settings: {{settings}}

## Limits
{{limits}}

- Tested only with the cameras described above. Other cameras, places and seasons can be much worse.
- Classes marked "too few to judge" or "never tested" must be treated as not working.

## Test results
{{results}}

## Files
- `assets/detector/radar.param`: SHA-256 `{{param_sha256}}`
- `assets/detector/radar.bin`: SHA-256 `{{bin_sha256}}`

## Licence
{{licence}}
