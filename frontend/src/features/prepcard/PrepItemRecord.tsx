// 준비 카드 항목의 승인·반려 기록 (04-api 1.5 approval, 기능명세서 2.5).
// 기록 이름("준비됨", "요청 기록됨")은 서버가 준 recordLabels를 승인 기록이 있을 때만 그린다.

import type { PrepCardItemApproval, RejectReason } from "@/api/types";
import { Badge } from "@/components/Badge";
import { Callout } from "@/components/Callout";
import { Disclosure } from "@/components/Disclosure";
import { formatDateTime } from "@/lib/format";
import {
  EDITABLE_KEYS,
  RECORD_FIELD_LABEL_KEYS,
} from "./text";
import { useLanguage, useT } from "@/i18n";

function RecordedValue({ value }: { value: unknown }) {
  if (Array.isArray(value)) {
    return (
      <ul className="list-disc space-y-0.5 pl-5">
        {value.map((line, i) => (
          <li key={`${i}-${String(line)}`}>{String(line)}</li>
        ))}
      </ul>
    );
  }
  const text =
    typeof value === "string"
      ? value
      : value == null
        ? ""
        : JSON.stringify(value);
  return <p className="whitespace-pre-wrap">{text}</p>;
}

export function PrepItemRecord({
  approval,
  rejectReasons,
}: {
  approval: PrepCardItemApproval;
  rejectReasons: RejectReason[] | undefined;
}) {
  const t = useT();
  const { language } = useLanguage();
  if (approval.action === "REJECT") {
    const reasonLabel =
      rejectReasons?.find((reason) => reason.code === approval.rejectReasonCode)
        ?.label ?? approval.rejectReasonCode;
    return (
      <Callout
        tone="red"
        role="group"
        aria-label={t("prep.rejectedTitle")}
        className="min-w-0 space-y-1"
      >
        <p className="font-semibold">{t("prep.rejectedTitle")}</p>
        {reasonLabel && (
          <p>
            {t("prep.rejectReasonRecordLabel")}: {reasonLabel}
          </p>
        )}
        {approval.rejectReasonText && (
          <p className="whitespace-pre-wrap">{approval.rejectReasonText}</p>
        )}
        <p className="text-xs">
          {t("prep.rejectedAtLabel")} {formatDateTime(approval.decidedAt)}
        </p>
      </Callout>
    );
  }

  const editable = approval.body.editable;
  return (
    <Callout
      tone="green"
      role="group"
      aria-label={approval.recordLabels.join(" · ") || t("prep.approvedPlain")}
      className="min-w-0 space-y-3"
    >
      <div className="flex flex-wrap items-center gap-1.5">
        {approval.recordLabels.map((label) => (
          <Badge key={label} tone="success">
            {label}
          </Badge>
        ))}
        <span className="font-medium">
          {approval.edited ? t("prep.approvedEdited") : t("prep.approvedPlain")}
        </span>
      </div>
      <p className="text-xs">
        {t("prep.decidedAtLabel")} {formatDateTime(approval.decidedAt)}
      </p>
      <Disclosure summary={t("prep.showRecordedBody")}>
        <section className="space-y-2">
          <h4 className="text-xs font-semibold">{t("prep.recordedBodyLabel")}</h4>
          {EDITABLE_KEYS.filter((key) => key in editable).map((key) => (
            <div
              key={key}
              lang={key === "answerTemplateJa" ? "ja" : undefined}
              className="min-w-0 space-y-1"
            >
              <p lang={language} className="text-xs">{t(RECORD_FIELD_LABEL_KEYS[key])}</p>
              <RecordedValue value={editable[key]} />
            </div>
          ))}
        </section>
      </Disclosure>
    </Callout>
  );
}
