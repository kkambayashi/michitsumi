package io.github.kkambayashi.michitsumi.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kkambayashi.michitsumi.BuildConfig
import io.github.kkambayashi.michitsumi.ui.common.noteStyle
import io.github.kkambayashi.michitsumi.ui.inventory.Fieldbook

/**
 * アプリについて（設定の枠の中で切り替えて出す）。バージョン（ver 0.1.0 の形）、外に送るもの（プライバシー）、使っている素材とライセンス。
 * 素材の出どころは app/fonts/README.md と docs/features.md の「天気の取り方」も参照
 */
@Composable
internal fun ColumnScope.AboutContent() {
    Text(
        "ミチツミ",
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        color = Fieldbook.Ink,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    )
    Text(
        "ver ${BuildConfig.VERSION_NAME}",
        fontFamily = Fieldbook.Data,
        fontSize = 13.sp,
        color = Fieldbook.Muted,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )

    Heading("外に送るもの")
    Item("歩いた場所（GPS）", "スマホの中だけに残します。サーバには送りません")
    Item("天気", "歩いた場所を 0.1 度（約 10 km）に丸めて、Open-Meteo に送ります")
    Item(
        "AI の名前",
        "パーツの名前を考えるときは、パーツの形・距離・日時をサーバに送ります。ニックネームを考えるときは、" +
            "パーツに付いている名前（新しい順に 12 個まで）・本数・合計距離を送ります。歩いた場所（位置）は送りません（設定でオフにできます）",
    )
    Item("みんなのタワー", "送ると、積んだパーツの形と置き方・高さ・ニックネームを、だれでも見られるようになります")
    // 持ち主の印（data/OwnerId。C）。送信したタワーだけでなく、一覧を取るたびに送るので、送っていない人の端末からも出ていく。
    // AI に頼むときも、サーバが回数を数えるのに送る（決定 57）
    // 新しく入れたアプリは乱数から作り、前の版で送ったことがあるアプリは端末の id から作ったまま（決定 90）
    Item("アプリごとの印", "アプリの中で作った印（前の版から使っていれば、端末の id から作った印。どちらも元の値は分からない形）をサーバに送ります。自分のタワーを見分けるのと、送りすぎを防ぐ回数の数えにだけ使い、ほかの人には見せません。アプリを入れ直すと、新しい印になります")

    Heading("使っている素材")
    Item("題字のフォント", "M PLUS Rounded 1c（SIL Open Font License 1.1）")
    Item("天気データ", "Open-Meteo.com（CC BY 4.0）")
    Item("地図", "Google マップ")
    Item("物理演算", "Box2D（Copyright (c) 2022 Erin Catto）・Boks2d（Copyright (c) 2026 João (@joaomcl)）。どちらも MIT License")
    Item("そのほか", "Jetpack Compose・Ktor・Reorderable・Maps Compose ほか（Apache License 2.0）")
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        color = Fieldbook.Muted,
        modifier = Modifier.padding(top = 16.dp, bottom = 2.dp).semantics { heading() },
    )
}

/** 名前と説明の 1 行 */
@Composable
private fun Item(name: String, detail: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text("・", fontSize = 14.sp, color = Fieldbook.Muted)
        Column {
            Text(name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Fieldbook.Ink)
            Text(detail, style = noteStyle, fontSize = 13.sp, color = Fieldbook.Ink)
        }
    }
}
