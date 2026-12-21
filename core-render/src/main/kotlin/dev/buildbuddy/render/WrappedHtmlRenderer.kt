package dev.buildbuddy.render

import dev.buildbuddy.model.WrappedReport

/**
 * Renders the Wrapped card as one self-contained HTML file: inline CSS, no external assets, no
 * network. Laid out as a 1080x1350 card so a screenshot is already the right shape for a post.
 */
object WrappedHtmlRenderer {

    const val CARD_WIDTH = 1080
    const val CARD_HEIGHT = 1350

    fun render(report: WrappedReport): String =
        if (!report.enoughData) renderThin(report) else renderFull(report)

    private fun renderFull(report: WrappedReport): String {
        val e = Format::escapeHtml
        val tiles = buildList {
            add(
                tile(
                    "Builds",
                    report.totalBuilds.toString(),
                    "${report.successRate}% green",
                )
            )
            report.longestBuild?.let {
                add(
                    tile(
                        "Longest build",
                        Format.duration(it.durationMs),
                        "${e(it.weekday)} at ${e(it.timeOfDay)}",
                    )
                )
            }
            report.fastestBuild?.let {
                add(tile("Fastest real build", Format.duration(it.durationMs), e(it.tasks)))
            }
            report.favouriteHour?.let {
                add(
                    tile(
                        "Favourite hour",
                        Format.hourLabel(it),
                        report.favouriteWeekday?.let { day -> "mostly on ${e(day)}" } ?: "",
                    )
                )
            }
            add(
                tile(
                    "Best green streak",
                    report.bestGreenStreak.toString(),
                    "builds without a red one",
                )
            )
            add(
                tile(
                    "Cache hero",
                    "${report.cacheRate}%",
                    "${report.tasksFromCache} tasks you never had to run",
                )
            )
            report.mostFailedTask?.let {
                add(
                    tile(
                        "Most failed task",
                        shorten(e(it.name)),
                        Format.plural(it.count, "failure"),
                    )
                )
            }
        }

        val projects = report.topProjects.mapIndexed { index, project ->
            """
            <li>
              <span class="rank">${index + 1}</span>
              <span class="pname">${e(project.name)}</span>
              <span class="ptime">${Format.duration(project.durationMs)}</span>
            </li>
            """.trimIndent()
        }.joinToString("\n")

        val personality = report.personality
        val personalityBlock = if (personality == null) "" else """
            <section class="personality">
              <div class="plabel">Your build personality</div>
              <div class="ptitle">${e(personality.title)}</div>
              <div class="pblurb">${e(personality.blurb)}</div>
            </section>
        """.trimIndent()

        return page(
            title = "Gradle Wrapped ${e(report.period.label)}",
            body = """
            <header>
              <div class="kicker">Gradle Wrapped</div>
              <h1>${e(report.period.label)}</h1>
            </header>

            <section class="hero">
              <div class="herolabel">You waited</div>
              <div class="heronum">${Format.hours(report.totalWaitMs)}</div>
              <div class="herosub">${Format.funUnit(report.totalWaitMs)}</div>
            </section>

            <section class="grid">
              ${tiles.joinToString("\n")}
            </section>

            ${if (projects.isBlank()) "" else """
            <section class="projects">
              <h2>Where the time went</h2>
              <ol>
            $projects
              </ol>
            </section>
            """.trimIndent()}

            $personalityBlock

            <footer>Generated on your machine by BuildBuddy. Nothing left this computer.</footer>
            """.trimIndent(),
        )
    }

    private fun renderThin(report: WrappedReport): String = page(
        title = "Gradle Wrapped ${Format.escapeHtml(report.period.label)}",
        body = """
        <header>
          <div class="kicker">Gradle Wrapped</div>
          <h1>${Format.escapeHtml(report.period.label)}</h1>
        </header>

        <section class="empty">
          <div class="emoji">&#127795;</div>
          <h2>Not enough builds yet</h2>
          <p>
            ${Format.plural(report.totalBuilds, "build")} recorded in this period.
            Wrapped needs at least ${WrappedReport.MIN_BUILDS} to say anything interesting.
          </p>
          <p class="hint">Keep building. Come back at the end of the month.</p>
        </section>

        <footer>Generated on your machine by BuildBuddy. Nothing left this computer.</footer>
        """.trimIndent(),
    )

    private fun tile(label: String, value: String, note: String): String = """
        <div class="tile">
          <div class="tlabel">${Format.escapeHtml(label)}</div>
          <div class="tvalue">$value</div>
          <div class="tnote">$note</div>
        </div>
    """.trimIndent()

    private fun shorten(path: String, max: Int = 26): String =
        if (path.length <= max) path else "..." + path.takeLast(max - 3)

    private fun page(title: String, body: String): String = """
<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>$title</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body {
    background: #10121a;
    display: flex;
    align-items: flex-start;
    justify-content: center;
    padding: 24px;
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
  }
  .card {
    width: ${CARD_WIDTH}px;
    height: ${CARD_HEIGHT}px;
    padding: 72px 68px 56px;
    display: flex;
    flex-direction: column;
    gap: 34px;
    color: #F4F6FF;
    background:
      radial-gradient(900px 620px at 15% -5%, rgba(111, 210, 255, 0.30), transparent 62%),
      radial-gradient(760px 560px at 105% 20%, rgba(255, 140, 190, 0.26), transparent 60%),
      linear-gradient(160deg, #1B1F3B 0%, #121430 48%, #0C0E22 100%);
    border-radius: 36px;
    overflow: hidden;
    position: relative;
  }
  .card::after {
    content: "";
    position: absolute;
    inset: 0;
    background-image: radial-gradient(rgba(255,255,255,0.05) 1px, transparent 1px);
    background-size: 22px 22px;
    pointer-events: none;
  }
  .kicker {
    font-size: 26px;
    letter-spacing: 0.34em;
    text-transform: uppercase;
    color: #8AEFFF;
    font-weight: 700;
  }
  h1 { font-size: 88px; line-height: 1; margin-top: 10px; letter-spacing: -0.02em; }
  .hero {
    padding: 34px 38px;
    border-radius: 26px;
    background: rgba(255,255,255,0.06);
    border: 1px solid rgba(255,255,255,0.10);
  }
  .herolabel { font-size: 24px; color: #AEB6E0; letter-spacing: 0.06em; }
  .heronum {
    font-size: 104px;
    font-weight: 800;
    line-height: 1.05;
    margin: 6px 0 4px;
    background: linear-gradient(92deg, #8AEFFF, #FFD3E4 70%);
    -webkit-background-clip: text;
    background-clip: text;
    color: transparent;
  }
  .herosub { font-size: 27px; color: #C9D0F2; }
  .grid { display: grid; grid-template-columns: repeat(2, 1fr); gap: 18px; }
  .tile {
    padding: 24px 26px;
    border-radius: 20px;
    background: rgba(255,255,255,0.05);
    border: 1px solid rgba(255,255,255,0.08);
    min-height: 136px;
  }
  .tlabel {
    font-size: 19px;
    text-transform: uppercase;
    letter-spacing: 0.12em;
    color: #939CCB;
    font-weight: 600;
  }
  .tvalue { font-size: 46px; font-weight: 700; margin: 8px 0 4px; letter-spacing: -0.01em; }
  .tnote { font-size: 20px; color: #B6BEE6; }
  .projects h2, .personality .plabel {
    font-size: 21px;
    text-transform: uppercase;
    letter-spacing: 0.16em;
    color: #939CCB;
    font-weight: 600;
  }
  .projects ol { list-style: none; margin-top: 14px; display: flex; flex-direction: column; gap: 10px; }
  .projects li { display: flex; align-items: center; gap: 18px; font-size: 28px; }
  .rank {
    width: 42px; height: 42px;
    border-radius: 50%;
    background: rgba(138,239,255,0.16);
    color: #8AEFFF;
    display: flex; align-items: center; justify-content: center;
    font-size: 21px; font-weight: 700;
    flex: none;
  }
  .pname { flex: 1; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  .ptime { color: #C9D0F2; font-variant-numeric: tabular-nums; }
  .personality { margin-top: auto; }
  .ptitle {
    font-size: 58px;
    font-weight: 800;
    margin: 8px 0 6px;
    background: linear-gradient(92deg, #FFD3E4, #8AEFFF 80%);
    -webkit-background-clip: text;
    background-clip: text;
    color: transparent;
  }
  .pblurb { font-size: 26px; color: #C9D0F2; max-width: 820px; }
  .empty { margin: auto 0; text-align: center; }
  .empty .emoji { font-size: 120px; }
  .empty h2 { font-size: 58px; margin: 18px 0 14px; }
  .empty p { font-size: 28px; color: #C9D0F2; max-width: 680px; margin: 0 auto 10px; }
  .empty .hint { color: #8AEFFF; }
  footer {
    font-size: 19px;
    color: #717AA8;
    border-top: 1px solid rgba(255,255,255,0.08);
    padding-top: 20px;
    margin-top: auto;
  }
  .personality + footer { margin-top: 26px; }
</style>
</head>
<body>
  <div class="card">
$body
  </div>
</body>
</html>
""".trimStart()
}
