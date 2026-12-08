The job failed during the Gradle **Java compilation** step:

- Task: `:app:compileDebugJavaWithJavac`
- File: `PlayerActivity.java`
- Lines: 627–636
- Cause: multiple **unclosed string literals**

The code contains strings split across lines without Java newline escapes. For example, lines ending with `append("\n` should include a closing quote and use `\n`, such as:

```java
sb.append("Title: ")
  .append(titleView != null ? titleView.getText() : "")
  .append("\n");
```

This same pattern repeats for the title, time, speed, decoder, and playlist text. Because Java compilation fails, Gradle cannot build the APK and GitHub Actions exits with code 1.

A source-level fix in [`PlayerActivity.java`](https://github.com/mo7areda343-jpg/Play-Video-Network-corrige/blob/a56fe8903d3051e58b44c1e1fcf95e0bd181f7f6/Play-Video-Network-updated/MediaHub/app/src/main/java/com/example/mediahub/PlayerActivity.java) should resolve it.
