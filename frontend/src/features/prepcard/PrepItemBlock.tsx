// 준비 카드의 변경 항목 한 덩어리 (기능명세서 3.6 세 구역의 표, 5.4, SC-5 ②~⑤·⑧).
// 숫자는 서버가 준 값을 그대로 보여 주고, 근거 기준과 현재 값은 비교만 한다.

import type { ReactNode } from "react";
import { Link } from "react-router-dom";
import { basisIssuePath } from "@/app/paths";
import type {
  ClauseRef,
  Count,
  CountPeriod,
  Observed,
  PrepCardItem,
} from "@/api/types";
import { Badge, DraftStatusBadge, SyntheticBadge } from "@/components/Badge";
import { Button } from "@/components/Button";
import { Callout } from "@/components/Callout";
import { ClampedText, Disclosure } from "@/components/Disclosure";
import { CountLines } from "@/components/CountLines";
import { formatCountLine, formatShortDate } from "@/lib/format";
import {
  ESTIMATED_DATE_NOTE,
  basisTypeLabel,
  changeKindLabel,
  verdictLabel,
} from "@/lib/labels";
import { ClauseButton } from "@/features/issue/ClauseButton";
import {
  BASE_DATE_PREFIX,
  BASE_UPDATE_PREFIX,
  BASIS_CLAUSES_PREFIX,
  BASIS_ISSUE_PREFIX,
  BASIS_PREFIX,
  FROM_PARAM,
  FULL_TEXT_NOTE,
  LINKED_POSSIBILITY,
  LINKED_POSSIBILITY_NOTE,
  MANUAL_CLAUSES_NOTE,
  NO_EXPECTED,
  NO_LINKED_CHANGE,
  NO_PAST_ISSUE,
  PRE_CHECK_PREFIX,
  RECORD_PREFIX,
  SECTION_ACTION,
  SECTION_EXPECTED,
  SECTION_LINKED,
  SECTION_OBSERVED,
  SECTION_WATCH,
  SELECTED_ITEM_LABEL,
  SELECT_ITEM_LABEL,
  TEMPLATES_READY_TEXT,
  countCompareText,
  countFullCompareText,
  inquiryCompareText,
  inquiryText,
  linkedChangeText,
  selectItemAria,
} from "./text";

// 세 구역: 좁은 화면(1280 미만)에서도 lg부터는 세 칸, 세 단 화면의 가운데 단이 좁은 1280~1535px에서는 쌓고, 2xl부터 다시 세 칸. 칸 사이는 선 하나
const SUB_SECTION_CLASSES =
  "min-w-0 space-y-2 border-t border-line py-3 break-words first:border-t-0 first:pt-0 lg:border-t-0 lg:border-l lg:px-4 lg:py-0 lg:first:border-l-0 lg:first:pl-0 xl:border-l-0 xl:border-t xl:px-0 xl:py-3 xl:first:border-t-0 xl:first:pt-0 2xl:border-t-0 2xl:border-l 2xl:px-4 2xl:py-0 2xl:first:border-l-0 2xl:first:pl-0";

function SubSection({
  title,
  children,
}: {
  title: string;
  children: ReactNode;
}) {
  return (
    <section className={SUB_SECTION_CLASSES}>
      <h4 className="text-xs leading-[1.4] font-medium text-sub">{title}</h4>
      <div className="space-y-2 text-sm text-ink">{children}</div>
    </section>
  );
}

function basisIssueLink(
  packageId: string,
  issueId: string,
  updateId: string,
): string {
  const search = new URLSearchParams({ [FROM_PARAM]: updateId });
  return `${basisIssuePath(packageId, issueId)}?${search.toString()}`;
}

function samePeriod(a: CountPeriod, b: CountPeriod): boolean {
  return a.related === b.related && a.total === b.total;
}

/** 전 기간·후 기간 건수나 판정 중 하나라도 근거 기준과 현재에서 다른 마켓만 고른다. 비교만 하고 계산하지 않는다 */
function changedMarkets(counts: Count[], currentCounts: Count[]) {
  return counts.flatMap((basis) => {
    const current = currentCounts.find((c) => c.market === basis.market);
    if (!current) return [];
    const same =
      samePeriod(basis.before, current.before) &&
      samePeriod(basis.after, current.after) &&
      verdictLabel(basis) === verdictLabel(current);
    return same ? [] : [{ basis, current }];
  });
}

/** 마켓 이름을 뺀 "전 a/b → 후 c/d · 판정" */
function periodsText(count: Count): string {
  return formatCountLine(count).slice(count.market.length + 1);
}

/** 후 기간만 달라졌으면 문서 예시처럼 짧게, 전 기간이나 판정도 달라졌으면 전후와 판정을 모두 보여 준다 */
function compareLine(basis: Count, current: Count): string {
  const onlyAfter =
    samePeriod(basis.before, current.before) &&
    verdictLabel(basis) === verdictLabel(current);
  return onlyAfter
    ? countCompareText(basis.market, basis.after, current.after)
    : countFullCompareText(
        basis.market,
        periodsText(basis),
        periodsText(current),
      );
}

function ObservedBody({
  observed,
  packageId,
  updateId,
}: {
  observed: Observed | null;
  packageId: string;
  updateId: string;
}) {
  if (!observed) return <p className="text-faint">{NO_PAST_ISSUE}</p>;
  const base = observed.baseUpdate;
  const diffs = changedMarkets(observed.counts, observed.currentCounts);
  const basisInquiry = observed.channelCounts.inquiry;
  const currentInquiry = observed.currentChannelCounts.inquiry;
  return (
    <>
      <p className="flex flex-wrap items-center gap-1.5">
        <span className="text-xs text-sub">{BASIS_ISSUE_PREFIX}</span>
        <Link
          to={basisIssueLink(packageId, observed.issue.id, updateId)}
          className="font-medium text-accent underline underline-offset-2"
        >
          {observed.issue.title}
        </Link>
      </p>
      <p>{observed.evidenceLabel}</p>
      <p className="text-sub">
        {BASE_UPDATE_PREFIX}: {base.label} ({BASE_DATE_PREFIX}{" "}
        {formatShortDate(base.baseDate)}
        {base.baseDateEstimated ? ` · ${ESTIMATED_DATE_NOTE}` : ""})
      </p>
      <CountLines counts={observed.counts} />
      {diffs.length > 0 && (
        <Callout tone="orange" className="px-3 py-2">
          <ul className="space-y-0.5 font-medium tabular-nums">
            {diffs.map(({ basis, current }) => (
              <li key={basis.market}>{compareLine(basis, current)}</li>
            ))}
          </ul>
        </Callout>
      )}
      {basisInquiry !== currentInquiry ? (
        <Callout tone="orange" className="px-3 py-2">
          <p className="font-medium tabular-nums">
            {inquiryCompareText(basisInquiry, currentInquiry)}
          </p>
        </Callout>
      ) : (
        <p>{inquiryText(basisInquiry)}</p>
      )}
    </>
  );
}

function ClauseItems({
  clauses,
  onOpenClause,
}: {
  clauses: ClauseRef[];
  onOpenClause: (clauseId: string) => void;
}) {
  return (
    <ul className="space-y-1">
      {clauses.map((clause) => (
        <li
          key={clause.id}
          className="flex flex-wrap items-center gap-1.5 break-words"
        >
          <ClauseButton clause={clause} onOpen={onOpenClause} />
          <span>{clause.title}</span>
          {clause.synthetic && <SyntheticBadge />}
        </li>
      ))}
    </ul>
  );
}

function LinkedBody({
  item,
  onOpenClause,
}: {
  item: PrepCardItem;
  onOpenClause: (clauseId: string) => void;
}) {
  const linked = item.linkedChange;
  if (linked) {
    return (
      <>
        <p className="flex flex-wrap items-center gap-1.5">
          <Badge tone="blue">{LINKED_POSSIBILITY}</Badge>
          <span>{linkedChangeText(linked.updateLabel, linked.title)}</span>
          {linked.synthetic && <SyntheticBadge />}
        </p>
        <p className="text-xs text-sub">{LINKED_POSSIBILITY_NOTE}</p>
      </>
    );
  }
  if (item.basisType === "MANUAL" && item.clauses.length > 0) {
    return (
      <>
        <p className="text-xs text-sub">{MANUAL_CLAUSES_NOTE}</p>
        <ClauseItems clauses={item.clauses} onOpenClause={onOpenClause} />
      </>
    );
  }
  return <p className="text-faint">{NO_LINKED_CHANGE}</p>;
}

function ActionBody({ item }: { item: PrepCardItem }) {
  // 승인 기록이 있을 때만 서버가 준 기록 이름("준비됨", "요청 기록됨")을 보여 준다(SC-5 ⑥)
  const labels =
    item.approval?.action === "APPROVE" ? item.approval.recordLabels : [];
  return (
    <>
      <div className="space-y-0.5">
        <p className="text-xs text-sub">{PRE_CHECK_PREFIX}</p>
        <ClampedText
          text={item.editable.preCheckRequest}
          lines={2}
          moreLabel="사전 확인 요청 더 보기"
        />
      </div>
      <p>{TEMPLATES_READY_TEXT}</p>
      <p className="text-xs text-sub">{FULL_TEXT_NOTE}</p>
      {labels.length > 0 && (
        <div className="flex flex-wrap items-center gap-1.5">
          <span className="text-xs text-sub">{RECORD_PREFIX}</span>
          {labels.map((label) => (
            <Badge key={label} tone="green">
              {label}
            </Badge>
          ))}
        </div>
      )}
    </>
  );
}

export function PrepItemBlock({
  item,
  packageId,
  updateId,
  selected,
  onSelect,
  onOpenClause,
}: {
  item: PrepCardItem;
  packageId: string;
  updateId: string;
  selected: boolean;
  onSelect: () => void;
  onOpenClause: (clauseId: string) => void;
}) {
  const change = item.changeItem;
  const basisClauses = item.basisType === "PAST_ISSUE" ? item.clauses : [];
  return (
    <article
      aria-label={change.title}
      className={`min-w-0 space-y-4 border-l-2 py-8 pl-4 break-words first:pt-6 ${
        selected ? "border-accent" : "border-transparent"
      }`}
    >
      <header className="space-y-1.5">
        <h3 className="text-body font-semibold leading-[1.4] text-ink">
          {change.title}
        </h3>
        <div className="flex flex-wrap items-center gap-1.5">
          <Badge>{changeKindLabel(change.kind)}</Badge>
          {change.synthetic && <SyntheticBadge />}
          <DraftStatusBadge status={item.status} />
        </div>
      </header>

      <div className="space-y-1 text-sm">
        <p className="flex flex-wrap items-center gap-1.5">
          <span className="text-xs text-sub">{BASIS_PREFIX}</span>
          <Badge tone="blue">{basisTypeLabel(item.basisType)}</Badge>
        </p>
        <Disclosure summary="근거 자세히 보기">
          <div className="space-y-2">
            <p className="text-sub">{change.description}</p>
            {item.basisReason && <p className="text-ink">{item.basisReason}</p>}
            {basisClauses.length > 0 && (
              <div className="space-y-1">
                <p className="text-xs text-sub">{BASIS_CLAUSES_PREFIX}</p>
                <ClauseItems
                  clauses={basisClauses}
                  onOpenClause={onOpenClause}
                />
              </div>
            )}
          </div>
        </Disclosure>
      </div>

      <div className="grid min-w-0 grid-cols-1 lg:grid-cols-3 xl:grid-cols-1 2xl:grid-cols-3">
        <SubSection title={SECTION_OBSERVED}>
          <ObservedBody
            observed={item.observed}
            packageId={packageId}
            updateId={updateId}
          />
        </SubSection>
        <SubSection title={SECTION_LINKED}>
          <LinkedBody item={item} onOpenClause={onOpenClause} />
        </SubSection>
        <SubSection title={SECTION_ACTION}>
          <ActionBody item={item} />
        </SubSection>
      </div>

      <Disclosure summary="예상 문의와 감시 항목 보기">
        <div className="space-y-1 text-sm">
          <h4 className="text-xs leading-[1.4] font-medium text-sub">
            {SECTION_EXPECTED}
          </h4>
          {item.editable.expectedInquiries.length === 0 ? (
            <p className="text-faint">{NO_EXPECTED}</p>
          ) : (
            <ul className="list-disc space-y-0.5 pl-5 text-ink">
              {item.editable.expectedInquiries.map((text, i) => (
                <li key={`${i}-${text}`}>{text}</li>
              ))}
            </ul>
          )}
        </div>
        <div className="space-y-1 text-sm">
          <h4 className="text-xs leading-[1.4] font-medium text-sub">
            {SECTION_WATCH}
          </h4>
          <p className="text-ink">{item.editable.watchItem}</p>
        </div>
      </Disclosure>

      <div className="flex flex-wrap items-center gap-2">
        <Button
          variant="secondary"
          aria-label={selectItemAria(change.title)}
          aria-pressed={selected}
          onClick={onSelect}
        >
          {SELECT_ITEM_LABEL}
        </Button>
        {selected && (
          <span className="text-xs text-sub">{SELECTED_ITEM_LABEL}</span>
        )}
      </div>
    </article>
  );
}
