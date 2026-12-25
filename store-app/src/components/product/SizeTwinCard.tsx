import React, { useState } from "react";
import {
  ActivityIndicator,
  Pressable,
  StyleSheet,
  Text,
  TextInput,
  View,
} from "react-native";
import Svg, { Circle, G, Line, Path } from "react-native-svg";
import { Minus, Plus } from "lucide-react-native";
import { Button } from "@/components/ui";
import {
  useSizeTwinQuery,
  type FitBreakdown,
  type FitFeedback,
  type SizeTwinResponse,
} from "@/features/reviews";
import { isApiError } from "@/types/problemDetail";
import { colors, fontFamilies, hitTargets, radii, spacing } from "@/theme";

const MIN_HEIGHT = 135;
const MAX_HEIGHT = 195;
const MIN_WEIGHT = 35;
const MAX_WEIGHT = 110;
const DEFAULT_HEIGHT = "158";
const DEFAULT_WEIGHT = "48";

const FIT_ROWS: { key: keyof FitBreakdown; label: string; color: string }[] = [
  { key: "runsSmallCount", label: "Chạy nhỏ", color: colors.error },
  { key: "trueToSizeCount", label: "Chuẩn size", color: colors.success },
  { key: "runsLargeCount", label: "Hơi rộng", color: colors.mocha },
];

const FIT_LABELS: Record<FitFeedback, string> = {
  RUNS_SMALL: "Hơi nhỏ",
  TRUE_TO_SIZE: "Chuẩn size",
  RUNS_LARGE: "Hơi rộng",
};

const SIZE_ORDER = ["XS", "S", "M", "L"] as const;

function parseClamped(raw: string, min: number, max: number, fallback: number) {
  const parsed = Number.parseInt(raw, 10);
  if (!Number.isFinite(parsed)) return fallback;
  return Math.min(max, Math.max(min, parsed));
}

interface DimensionFieldProps {
  label: string;
  unit: string;
  value: string;
  min: number;
  max: number;
  onChange: (next: string) => void;
  onBlurClamp: () => void;
}

function DimensionField({ label, unit, value, min, max, onChange, onBlurClamp }: DimensionFieldProps) {
  const numeric = Number.parseInt(value, 10);
  const step = (delta: number) => {
    const base = Number.isFinite(numeric) ? numeric : min;
    onChange(String(Math.min(max, Math.max(min, base + delta))));
  };

  return (
    <View style={styles.field}>
      <Text style={styles.fieldLabel}>{label}</Text>
      <View style={styles.fieldRow}>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={`Giảm ${label.toLowerCase()}`}
          onPress={() => step(-1)}
          style={styles.stepBtn}
        >
          <Minus size={15} color={colors.charcoal} strokeWidth={2} />
        </Pressable>
        <View style={styles.inputWrap}>
          <TextInput
            accessibilityLabel={`${label} (${unit})`}
            value={value}
            onChangeText={(text) => onChange(text.replace(/[^0-9]/g, "").slice(0, 3))}
            onBlur={onBlurClamp}
            onSubmitEditing={onBlurClamp}
            keyboardType="number-pad"
            maxLength={3}
            selectTextOnFocus
            style={styles.input}
          />
          <Text style={styles.unit}>{unit}</Text>
        </View>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={`Tăng ${label.toLowerCase()}`}
          onPress={() => step(1)}
          style={styles.stepBtn}
        >
          <Plus size={15} color={colors.charcoal} strokeWidth={2} />
        </Pressable>
      </View>
      <Text style={styles.rangeHint}>
        {min}–{max} {unit}
      </Text>
    </View>
  );
}

/** Shoulder y=30 → ankle y=270; the garment hem sits at relativePositionPct of that span. */
function HemSilhouette({ guide, heightCm }: { guide: SizeTwinResponse["hemGuide"]; heightCm: number }) {
  const pct = Math.min(100, Math.max(0, guide.relativePositionPct));
  const hemY = 30 + 240 * (pct / 100);

  return (
    <View style={styles.gaugeWrap}>
      <Svg width={132} height={248} viewBox="0 0 160 300" accessibilityLabel={`Độ dài gấu: ${guide.label}`}>
        <G fill="none" stroke={colors.greige} strokeWidth={2} strokeLinecap="round">
          <Circle cx={80} cy={18} r={12} />
          <Path d="M80 30 V150" />
          <Path d="M62 42 Q80 36 98 42 L102 140 Q80 146 58 140 Z" />
          <Path d="M72 150 L68 270" />
          <Path d="M88 150 L92 270" />
          <Path d="M64 270 H72 M88 270 H96" />
        </G>

        <Path
          d={`M58 42 Q80 38 102 42 L108 ${hemY} Q80 ${hemY + 6} 52 ${hemY} Z`}
          fill={colors.blush}
          fillOpacity={0.6}
          stroke={colors.mocha}
          strokeWidth={2}
        />

        <Line
          x1={28}
          y1={hemY}
          x2={132}
          y2={hemY}
          stroke={colors.charcoal}
          strokeWidth={1.5}
          strokeDasharray="4 3"
        />
        <Circle cx={80} cy={hemY} r={3.2} fill={colors.charcoal} />
      </Svg>
      <Text style={styles.hemLabel}>{guide.label}</Text>
      <Text style={styles.hemMeta}>
        {heightCm} cm · vị trí gấu {Math.round(pct)}%
      </Text>
    </View>
  );
}

function TwinList({ twins }: { twins: SizeTwinResponse["twins"] }) {
  const visible = twins.slice(0, 5);
  if (visible.length === 0) return null;
  return (
    <View style={styles.twinList}>
      <Text style={styles.sectionLabel}>Khách có vóc dáng tương đồng</Text>
      {visible.map((twin, index) => (
        <View key={`${twin.reviewerName}-${index}`} style={styles.twinRow}>
          <View style={styles.twinHead}>
            <Text style={styles.twinName}>{twin.reviewerName}</Text>
            {twin.heightCm != null && twin.weightKg != null ? (
              <Text style={styles.twinMeta}>
                {twin.heightCm} cm · {twin.weightKg} kg
              </Text>
            ) : null}
            {twin.purchasedSize ? (
              <View style={styles.twinSizePill}>
                <Text style={styles.twinSizeText}>Size {twin.purchasedSize}</Text>
              </View>
            ) : null}
            <Text style={styles.twinFit}>{FIT_LABELS[twin.fitFeedback]}</Text>
          </View>
          {twin.comment ? <Text style={styles.twinComment}>{twin.comment}</Text> : null}
        </View>
      ))}
    </View>
  );
}

export function SizeTwinCard({ slug }: { slug: string }) {
  const [heightDraft, setHeightDraft] = useState(DEFAULT_HEIGHT);
  const [weightDraft, setWeightDraft] = useState(DEFAULT_WEIGHT);
  const [submitted, setSubmitted] = useState<{ heightCm: number; weightKg: number } | null>(null);

  const query = useSizeTwinQuery(
    slug,
    submitted?.heightCm ?? Number(DEFAULT_HEIGHT),
    submitted?.weightKg ?? Number(DEFAULT_WEIGHT),
    submitted !== null,
  );
  const data = query.data;

  const submit = () => {
    const heightCm = parseClamped(heightDraft, MIN_HEIGHT, MAX_HEIGHT, Number(DEFAULT_HEIGHT));
    const weightKg = parseClamped(weightDraft, MIN_WEIGHT, MAX_WEIGHT, Number(DEFAULT_WEIGHT));
    setHeightDraft(String(heightCm));
    setWeightDraft(String(weightKg));
    setSubmitted({ heightCm, weightKg });
  };

  const fitTotal = data
    ? data.fitBreakdown.runsSmallCount +
      data.fitBreakdown.trueToSizeCount +
      data.fitBreakdown.runsLargeCount
    : 0;

  return (
    <View accessibilityLabel="Tìm size theo vóc dáng và độ dài dự kiến" style={styles.card}>
      <Text style={styles.eyebrow}>Size Twin Finder</Text>
      <Text style={styles.title}>Tìm size theo vóc dáng &amp; độ dài dự kiến</Text>
      <Text style={styles.subtitle}>
        So sánh với đánh giá thật của khách có chiều cao, cân nặng tương đồng và xem gấu áo/váy rơi
        ở đâu trên cơ thể.
      </Text>

      <View style={styles.fieldsRow}>
        <DimensionField
          label="Chiều cao"
          unit="cm"
          value={heightDraft}
          min={MIN_HEIGHT}
          max={MAX_HEIGHT}
          onChange={setHeightDraft}
          onBlurClamp={() => setHeightDraft(String(parseClamped(heightDraft, MIN_HEIGHT, MAX_HEIGHT, Number(DEFAULT_HEIGHT))))}
        />
        <DimensionField
          label="Cân nặng"
          unit="kg"
          value={weightDraft}
          min={MIN_WEIGHT}
          max={MAX_WEIGHT}
          onChange={setWeightDraft}
          onBlurClamp={() => setWeightDraft(String(parseClamped(weightDraft, MIN_WEIGHT, MAX_WEIGHT, Number(DEFAULT_WEIGHT))))}
        />
      </View>

      <Button
        label="Xem gợi ý"
        fullWidth
        loading={query.isFetching}
        onPress={submit}
        style={{ marginTop: spacing.md }}
      />

      {submitted === null ? (
        <Text style={styles.idleNote}>
          Nhập chiều cao và cân nặng rồi bấm “Xem gợi ý” để xem kết quả.
        </Text>
      ) : query.isLoading ? (
        <View style={styles.stateBox} accessibilityLiveRegion="polite">
          <ActivityIndicator size="small" color={colors.charcoal} />
          <Text style={styles.stateText}>Đang tìm khách có vóc dáng tương đồng…</Text>
        </View>
      ) : query.isError ? (
        <View style={styles.errorBox} accessibilityRole="alert">
          <Text style={styles.errorTitle}>Không lấy được gợi ý size</Text>
          <Text style={styles.errorText}>
            {isApiError(query.error)
              ? query.error.detail
              : "Vui lòng kiểm tra kết nối mạng và thử lại."}
          </Text>
          <Button
            label="Thử lại"
            variant="secondary"
            onPress={() => void query.refetch()}
            style={{ marginTop: spacing.sm, alignSelf: "flex-start" }}
          />
        </View>
      ) : data ? (
        <View style={{ marginTop: spacing.lg, gap: spacing.lg }}>
          <HemSilhouette guide={data.hemGuide} heightCm={data.heightCm} />

          {data.confidenceSource === "REVIEWS" && data.matchedCount > 0 ? (
            <View style={{ gap: spacing.md }}>
              <View style={styles.recommendRow}>
                <View style={styles.recommendBadge}>
                  <Text style={styles.recommendBadgeText}>
                    Size {data.recommendedSize ?? "—"}
                  </Text>
                </View>
                <Text style={styles.recommendShare}>
                  <Text style={styles.recommendShareStrong}>
                    {data.recommendedSizeSharePct}%
                  </Text>{" "}
                  trong {data.matchedCount} khách tương đồng (±{data.toleranceHeightCm} cm, ±
                  {data.toleranceWeightKg} kg)
                </Text>
              </View>

              <View style={{ gap: spacing.sm }}>
                {FIT_ROWS.map((row) => {
                  const count = data.fitBreakdown[row.key];
                  const pct = fitTotal > 0 ? Math.round((count / fitTotal) * 100) : 0;
                  return (
                    <View key={row.key} style={styles.fitRow}>
                      <Text style={styles.fitLabel}>{row.label}</Text>
                      <View style={styles.fitTrack}>
                        <View
                          style={[
                            styles.fitFill,
                            { width: `${pct}%`, backgroundColor: row.color },
                          ]}
                        />
                      </View>
                      <Text style={styles.fitValue}>
                        {count} · {pct}%
                      </Text>
                    </View>
                  );
                })}
              </View>

              <View style={styles.sizeChips}>
                {SIZE_ORDER.map((size) => {
                  const count = data.sizeCounts?.[size] ?? 0;
                  const active = size === data.recommendedSize;
                  return (
                    <View
                      key={size}
                      style={[styles.sizeChip, active && styles.sizeChipActive]}
                    >
                      <Text
                        style={[
                          styles.sizeChipText,
                          active && styles.sizeChipTextActive,
                        ]}
                      >
                        {size} · {count}
                      </Text>
                    </View>
                  );
                })}
              </View>

              <TwinList twins={data.twins} />
            </View>
          ) : (
            <View style={styles.fallbackBox}>
              <Text style={styles.fallbackTitle}>
                Chưa có đánh giá từ khách có vóc dáng tương đồng (±{data.toleranceHeightCm} cm, ±
                {data.toleranceWeightKg} kg)
              </Text>
              <Text style={styles.fallbackText}>
                Gợi ý tham khảo theo bảng size SNIDEL, chưa có dữ liệu khách tương đồng.
              </Text>
              {data.recommendedSize ? (
                <Text style={styles.fallbackText}>
                  Size tham khảo:{" "}
                  <Text style={styles.fallbackStrong}>Size {data.recommendedSize}</Text>
                </Text>
              ) : (
                <Text style={styles.fallbackText}>
                  Chưa có size gợi ý cho vóc dáng này. Vui lòng tham khảo bảng size SNIDEL hoặc
                  liên hệ tư vấn.
                </Text>
              )}
            </View>
          )}
        </View>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  card: {
    borderRadius: radii.lg,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: colors.ivory,
    padding: spacing.lg,
  },
  eyebrow: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 10,
    letterSpacing: 1.8,
    textTransform: "uppercase",
  },
  title: {
    color: colors.charcoal,
    fontFamily: fontFamilies.displayBold,
    fontSize: 22,
    lineHeight: 29,
    fontStyle: "italic",
    marginTop: 4,
  },
  subtitle: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 13,
    lineHeight: 19,
    marginTop: 6,
  },
  fieldsRow: {
    flexDirection: "row",
    gap: spacing.md,
    marginTop: spacing.lg,
  },
  field: {
    flex: 1,
    gap: 6,
  },
  fieldLabel: {
    color: colors.charcoal,
    fontFamily: fontFamilies.sansMedium,
    fontSize: 13,
  },
  fieldRow: {
    flexDirection: "row",
    alignItems: "center",
    gap: 6,
  },
  stepBtn: {
    width: 36,
    height: hitTargets.minHeight,
    borderRadius: radii.pill,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: colors.cream,
    alignItems: "center",
    justifyContent: "center",
  },
  inputWrap: {
    flex: 1,
    minWidth: 0,
    flexDirection: "row",
    alignItems: "center",
    height: hitTargets.minHeight,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: "#FFFFFF",
    paddingHorizontal: spacing.sm,
  },
  input: {
    flex: 1,
    minWidth: 0,
    color: colors.charcoal,
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 14,
    textAlign: "center",
    paddingVertical: 0,
  },
  unit: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 12,
  },
  rangeHint: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 11,
  },
  idleNote: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 13,
    lineHeight: 19,
    marginTop: spacing.lg,
  },
  stateBox: {
    marginTop: spacing.lg,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: colors.cream,
    padding: spacing.lg,
    alignItems: "center",
    gap: spacing.sm,
  },
  stateText: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 13,
  },
  errorBox: {
    marginTop: spacing.lg,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.error,
    backgroundColor: "#FDF2F3",
    padding: spacing.lg,
  },
  errorTitle: {
    color: colors.charcoal,
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 14,
  },
  errorText: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 13,
    lineHeight: 19,
    marginTop: 4,
  },
  gaugeWrap: {
    alignItems: "center",
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: colors.cream,
    paddingVertical: spacing.md,
    paddingHorizontal: spacing.lg,
  },
  hemLabel: {
    color: colors.charcoal,
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 13,
    textAlign: "center",
    marginTop: spacing.sm,
  },
  hemMeta: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 11,
    marginTop: 2,
  },
  recommendRow: {
    flexDirection: "row",
    flexWrap: "wrap",
    alignItems: "center",
    gap: spacing.sm,
  },
  recommendBadge: {
    borderRadius: radii.pill,
    backgroundColor: colors.charcoal,
    paddingHorizontal: spacing.lg,
    paddingVertical: 6,
  },
  recommendBadgeText: {
    color: colors.ivory,
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 13,
    letterSpacing: 0.6,
  },
  recommendShare: {
    flex: 1,
    minWidth: 140,
    color: colors.mocha,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 13,
    lineHeight: 19,
  },
  recommendShareStrong: {
    color: colors.charcoal,
    fontFamily: fontFamilies.sansSemiBold,
  },
  fitRow: {
    flexDirection: "row",
    alignItems: "center",
    gap: spacing.sm,
  },
  fitLabel: {
    width: 74,
    color: colors.mocha,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 12,
  },
  fitTrack: {
    flex: 1,
    height: 8,
    borderRadius: radii.pill,
    backgroundColor: colors.beige,
    overflow: "hidden",
  },
  fitFill: {
    height: "100%",
    borderRadius: radii.pill,
  },
  fitValue: {
    width: 62,
    textAlign: "right",
    color: colors.charcoal,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 12,
  },
  sizeChips: {
    flexDirection: "row",
    flexWrap: "wrap",
    gap: spacing.sm,
  },
  sizeChip: {
    borderRadius: radii.pill,
    borderWidth: 1,
    borderColor: colors.border,
    paddingHorizontal: spacing.md,
    paddingVertical: 5,
  },
  sizeChipActive: {
    borderColor: colors.charcoal,
    backgroundColor: colors.charcoal,
  },
  sizeChipText: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansMedium,
    fontSize: 12,
  },
  sizeChipTextActive: {
    color: colors.ivory,
  },
  twinList: {
    borderTopWidth: 1,
    borderTopColor: colors.border,
    paddingTop: spacing.md,
  },
  sectionLabel: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 10,
    letterSpacing: 1.6,
    textTransform: "uppercase",
    marginBottom: spacing.sm,
  },
  twinRow: {
    paddingVertical: spacing.sm,
    borderBottomWidth: StyleSheet.hairlineWidth,
    borderBottomColor: colors.border,
  },
  twinHead: {
    flexDirection: "row",
    flexWrap: "wrap",
    alignItems: "center",
    gap: 8,
  },
  twinName: {
    color: colors.charcoal,
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 13,
  },
  twinMeta: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 12,
  },
  twinSizePill: {
    borderRadius: radii.pill,
    borderWidth: 1,
    borderColor: colors.border,
    paddingHorizontal: 8,
    paddingVertical: 1,
  },
  twinSizeText: {
    color: colors.charcoal,
    fontFamily: fontFamilies.sansMedium,
    fontSize: 11,
  },
  twinFit: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansMedium,
    fontSize: 11,
    textTransform: "uppercase",
    letterSpacing: 0.6,
  },
  twinComment: {
    color: colors.charcoal,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 13,
    lineHeight: 19,
    marginTop: 4,
  },
  fallbackBox: {
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: colors.cream,
    padding: spacing.lg,
    gap: 6,
  },
  fallbackTitle: {
    color: colors.charcoal,
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 14,
    lineHeight: 20,
  },
  fallbackText: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 13,
    lineHeight: 19,
  },
  fallbackStrong: {
    color: colors.charcoal,
    fontFamily: fontFamilies.sansSemiBold,
  },
});
