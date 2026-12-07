# Example assets

`assets/example_video.mp4` is the clip served by the built-in Example source
(`asset:///example_video.mp4`). It is packaged only in `debug` and the baseline-profile
`nonMinified*` / `benchmark*` build types, never in `release`.

The clip is self-generated with ffmpeg's synthetic test sources, so it contains no third-party media:

```
ffmpeg -f lavfi -i testsrc=size=640x360:rate=24 -f lavfi -i sine=frequency=440 -t 4 -c:v libx264 -pix_fmt yuv420p -profile:v baseline -c:a aac -b:a 64k -shortest -movflags +faststart animeworld/src/examples/assets/example_video.mp4
```
