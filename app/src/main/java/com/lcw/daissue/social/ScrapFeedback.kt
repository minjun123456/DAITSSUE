package com.lcw.daissue.social

import com.google.android.gms.tasks.Task

internal fun scrapMessage(result: Task<Boolean>): String = when {
    !result.isSuccessful -> "스크랩 처리에 실패했습니다. 다시 시도해 주세요."
    result.result -> "이슈가 스크랩되었습니다."
    else -> "스크랩이 해제되었습니다."
}
