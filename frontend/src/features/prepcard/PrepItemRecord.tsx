// 준비 카드 항목의 승인·반려 기록 (04-api 1.5 approval, 기능명세서 2.5).
// 기록 이름("준비됨", "요청 기록됨")은 서버가 준 recordLabels를 승인 기록이 있을 때만 그린다.

import type { PrepCardItemApproval, RejectReason } from "@/api/types";
import { Badge } from "@/components/Badge";
import { Callout } from "@/components/Callout";
import { Disclosure } from "@/components/Disclosure";
import { formatDateTime } from "@/lib/format";
import {
  APPROVED_EDITED,
  APPROVED_PLAIN,
  DECIDED_AT_LABEL,
  EDITABLE_KEYS,
  RECORD_FIELD_LABELS,
  RECORDED_BODY_LABEL,
  REJECTED_AT_LABEL,
  REJECTED_TITLE,
  REJECT_REASON_RECORD_LABEL,
} from "./text";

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
  if (approval.action === "REJECT") {
    const reasonLabel =
      rejectReasons?.find((reason) => reason.code === approval.rejectReasonCode)
        ?.label ?? approval.rejectReasonCode;
    return (
      <Callout
        tone="red"
        role="group"
        aria-label={REJECTED_TITLE}
        className="min-w-0 space-y-1"
      >
        <p className="font-semibold">{REJECTED_TITLE}</p>
        {reasonLabel && (
          <p>
            {REJECT_REASON_RECORD_LABEL}: {reasonLabel}
          </p>
        )}
        {approval.rejectReasonText && (
          <p className="whitespace-pre-wrap">{approval.rejectReasonText}</p>
        )}
        <p className="text-xs">
          {REJECTED_AT_LABEL} {formatDateTime(approval.decidedAt)}
        </p>
      </Callout>
    );
  }

  const editable = approval.body.editable;
  return (
    <Callout
      tone="green"
      role="group"
      aria-label={approval.recordLabels.join(" · ") || APPROVED_PLAIN}
      className="min-w-0 space-y-3"
    >
      <div className="flex flex-wrap items-center gap-1.5">
        {approval.recordLabels.map((label) => (
          <Badge key={label} tone="success">
            {label}
          </Badge>
        ))}
        <span className="font-medium">
          {approval.edited ? APPROVED_EDITED : APPROVED_PLAIN}
        </span>
      </div>
      <p className="text-xs">
        {DECIDED_AT_LABEL} {formatDateTime(approval.decidedAt)}
      </p>
      <Disclosure summary="기록된 본문 보기">
        <section className="space-y-2">
          <h4 className="text-xs font-semibold">{RECORDED_BODY_LABEL}</h4>
          {EDITABLE_KEYS.filter((key) => key in editable).map((key) => (
            <div
              key={key}
              lang={key === "answerTemplateJa" ? "ja" : undefined}
              className="min-w-0 space-y-1"
            >
              <p lang="ko" className="text-xs">{RECORD_FIELD_LABELS[key]}</p>
              <RecordedValue value={editable[key]} />
            </div>
          ))}
        </section>
      </Disclosure>
    </Callout>
  );
}
