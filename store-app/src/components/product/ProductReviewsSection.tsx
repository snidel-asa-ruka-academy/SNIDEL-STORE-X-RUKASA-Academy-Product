import React, { useState } from "react";
import {
  ActivityIndicator,
  Pressable,
  StyleSheet,
  Text,
  TextInput,
  View,
} from "react-native";
import { ChevronDown, ChevronUp, Sparkles, Star } from "lucide-react-native";
import { Button } from "@/components/ui";
import { useAuthStore } from "@/features/auth";
import {
  useProductReviewSummaryQuery,
  useProductReviewsQuery,
  useReviewEligibilityQuery,
  useSubmitReviewMutation,
  type FitFeedback,
  type ProductReview,
} from "@/features/reviews";
import { formatDateVN } from "@/lib/format";
import { isApiError } from "@/types/problemDetail";
import { colors, fontFamilies, hitTargets, radii, spacing } from "@/theme";

const FIT_LABELS: Record<FitFeedback, string> = {
  RUNS_SMALL: "Chật",
  TRUE_TO_SIZE: "Vừa",
  RUNS_LARGE: "Rộng",
};

const FIT_OPTIONS: { value: FitFeedback; label: string }[] = [
  { value: "RUNS_SMALL", label: "Chật" },
  { value: "TRUE_TO_SIZE", label: "Vừa" },
  { value: "RUNS_LARGE", label: "Rộng" },
];

const FIT_BARS: { key: FitFeedback; label: string; color: string }[] = [
  { key: "RUNS_SMALL", label: "Chật", color: colors.error },
  { key: "TRUE_TO_SIZE", label: "Vừa", color: colors.success },
  { key: "RUNS_LARGE", label: "Rộng", color: colors.mocha },
];

const RATINGS = [1, 2, 3, 4, 5] as const;

function Stars({
  rating,
  size = 14,
  interactive = false,
  onSelect,
}: {
  rating: number;
  size?: number;
  interactive?: boolean;
  onSelect?: (value: number) => void;
}) {
  return (
    <View style={styles.starsRow} accessibilityLabel={`${rating} trên 5 sao`}>
      {RATINGS.map((value) => {
        const filled = value <= rating;
        const star = (
          <Star
            size={size}
            color={filled ? colors.warning : colors.greige}
            fill={filled ? colors.warning : "transparent"}
            strokeWidth={1.8}
          />
        );
        if (!interactive) {
          return <View key={value}>{star}</View>;
        }
        return (
          <Pressable
            key={value}
            accessibilityRole="button"
            accessibilityLabel={`Chọn ${value} sao`}
            onPress={() => onSelect?.(value)}
            hitSlop={6}
            style={styles.starButton}
          >
            {star}
          </Pressable>
        );
      })}
    </View>
  );
}

function ReviewCard({ review }: { review: ProductReview }) {
  const hasBody = review.heightCm != null || review.weightKg != null;
  return (
    <View style={styles.reviewCard}>
      <View style={styles.reviewHead}>
        <Text style={styles.reviewerName}>{review.reviewerName}</Text>
        <Stars rating={review.rating} />
      </View>
      <View style={styles.tagRow}>
        {review.verifiedPurchase ? (
          <View style={styles.verifiedPill}>
            <Text style={styles.verifiedText}>Đã mua hàng</Text>
          </View>
        ) : null}
        <View style={styles.fitPill}>
          <Text style={styles.fitPillText}>{FIT_LABELS[review.fitFeedback]}</Text>
        </View>
        {review.purchasedSize ? (
          <View style={styles.sizePill}>
            <Text style={styles.sizePillText}>Size {review.purchasedSize}</Text>
          </View>
        ) : null}
      </View>
      {hasBody ? (
        <Text style={styles.bodyMeta}>
          {[
            review.heightCm != null ? `${review.heightCm} cm` : null,
            review.weightKg != null ? `${review.weightKg} kg` : null,
          ]
            .filter(Boolean)
            .join(" · ")}
        </Text>
      ) : null}
      {review.comment ? <Text style={styles.reviewComment}>{review.comment}</Text> : null}
      <Text style={styles.reviewDate}>{formatDateVN(review.createdAt)}</Text>
    </View>
  );
}

function ReviewForm({
  slug,
  purchasedSize,
  onSubmitted,
}: {
  slug: string;
  purchasedSize: string | null;
  onSubmitted: () => void;
}) {
  const mutation = useSubmitReviewMutation(slug);
  const [rating, setRating] = useState(0);
  const [fitFeedback, setFitFeedback] = useState<FitFeedback | null>(null);
  const [heightDraft, setHeightDraft] = useState("");
  const [weightDraft, setWeightDraft] = useState("");
  const [comment, setComment] = useState("");
  const [formError, setFormError] = useState<string | null>(null);

  const handleSubmit = async () => {
    if (mutation.isPending) return;
    const trimmedComment = comment.trim();
    if (rating < 1) {
      setFormError("Vui lòng chọn số sao đánh giá.");
      return;
    }
    if (!fitFeedback) {
      setFormError("Vui lòng chọn phản hồi form dáng.");
      return;
    }
    if (!trimmedComment) {
      setFormError("Vui lòng nhập nội dung đánh giá.");
      return;
    }
    const heightCm = heightDraft ? Number.parseInt(heightDraft, 10) : null;
    const weightKg = weightDraft ? Number.parseInt(weightDraft, 10) : null;
    if (heightCm != null && (!Number.isFinite(heightCm) || heightCm < 100 || heightCm > 250)) {
      setFormError("Chiều cao phải từ 100 đến 250 cm.");
      return;
    }
    if (weightKg != null && (!Number.isFinite(weightKg) || weightKg < 20 || weightKg > 300)) {
      setFormError("Cân nặng phải từ 20 đến 300 kg.");
      return;
    }
    setFormError(null);
    try {
      await mutation.mutateAsync({
        rating,
        fitFeedback,
        heightCm: heightCm ?? undefined,
        weightKg: weightKg ?? undefined,
        comment: trimmedComment,
      });
      setRating(0);
      setFitFeedback(null);
      setHeightDraft("");
      setWeightDraft("");
      setComment("");
      onSubmitted();
    } catch (caught) {
      if (isApiError(caught)) {
        if (caught.status === 409) {
          setFormError(caught.detail || "Bạn đã đánh giá sản phẩm này rồi.");
          return;
        }
        if (caught.status === 403) {
          setFormError(caught.detail || "Bạn cần mua sản phẩm này trước khi đánh giá.");
          return;
        }
        if (caught.status === 400) {
          const fieldError =
            caught.errors?.comment ??
            caught.errors?.rating ??
            caught.errors?.fitFeedback ??
            caught.errors?.heightCm ??
            caught.errors?.weightKg;
          setFormError(fieldError ?? caught.detail);
          return;
        }
        setFormError(caught.detail || "Không thể gửi đánh giá. Vui lòng thử lại.");
        return;
      }
      setFormError("Không thể kết nối máy chủ. Vui lòng kiểm tra mạng và thử lại.");
    }
  };

  return (
    <View style={styles.form}>
      <Text style={styles.fieldLabel}>Số sao</Text>
      <Stars rating={rating} size={26} interactive onSelect={(value) => {
        setRating(value);
        if (formError) setFormError(null);
      }} />

      <Text style={styles.fieldLabel}>Form dáng</Text>
      <View style={styles.fitOptionsRow}>
        {FIT_OPTIONS.map((option) => {
          const active = fitFeedback === option.value;
          return (
            <Pressable
              key={option.value}
              accessibilityRole="button"
              accessibilityLabel={`Form dáng ${option.label}`}
              accessibilityState={{ selected: active }}
              onPress={() => {
                setFitFeedback(option.value);
                if (formError) setFormError(null);
              }}
              style={[styles.fitOption, active && styles.fitOptionActive]}
            >
              <Text style={[styles.fitOptionText, active && styles.fitOptionTextActive]}>
                {option.label}
              </Text>
            </Pressable>
          );
        })}
      </View>

      {purchasedSize ? (
        <Text style={styles.purchasedNote}>Size đã mua: {purchasedSize}</Text>
      ) : null}

      <View style={styles.dimensionsRow}>
        <View style={styles.dimensionField}>
          <Text style={styles.fieldLabel}>Chiều cao (cm)</Text>
          <TextInput
            accessibilityLabel="Chiều cao (cm)"
            value={heightDraft}
            onChangeText={(text) => setHeightDraft(text.replace(/[^0-9]/g, "").slice(0, 3))}
            keyboardType="number-pad"
            maxLength={3}
            placeholder="Không bắt buộc"
            placeholderTextColor={colors.mocha}
            style={styles.input}
          />
        </View>
        <View style={styles.dimensionField}>
          <Text style={styles.fieldLabel}>Cân nặng (kg)</Text>
          <TextInput
            accessibilityLabel="Cân nặng (kg)"
            value={weightDraft}
            onChangeText={(text) => setWeightDraft(text.replace(/[^0-9]/g, "").slice(0, 3))}
            keyboardType="number-pad"
            maxLength={3}
            placeholder="Không bắt buộc"
            placeholderTextColor={colors.mocha}
            style={styles.input}
          />
        </View>
      </View>

      <Text style={styles.fieldLabel}>Cảm nhận của bạn</Text>
      <TextInput
        accessibilityLabel="Cảm nhận của bạn"
        value={comment}
        onChangeText={(text) => {
          setComment(text);
          if (formError) setFormError(null);
        }}
        placeholder="Chia sẻ về chất liệu, form dáng và cách mặc…"
        placeholderTextColor={colors.mocha}
        multiline
        maxLength={1000}
        editable={!mutation.isPending}
        style={[styles.input, styles.commentInput]}
      />
      <Text style={styles.counter}>{comment.length}/1000</Text>

      {formError ? (
        <Text accessibilityRole="alert" style={styles.formError}>
          {formError}
        </Text>
      ) : null}

      <Button
        label={mutation.isPending ? "Đang gửi đánh giá…" : "Gửi đánh giá"}
        fullWidth
        loading={mutation.isPending}
        onPress={() => void handleSubmit()}
      />
    </View>
  );
}

export function ProductReviewsSection({ slug }: { slug: string }) {
  const reviewsQuery = useProductReviewsQuery(slug);
  const aiSummaryQuery = useProductReviewSummaryQuery(slug);
  const aiSummary =
    aiSummaryQuery.data?.available === true ? aiSummaryQuery.data : null;
  const profile = useAuthStore((s) => s.profile);
  const signedIn = Boolean(profile);
  const eligibilityQuery = useReviewEligibilityQuery(slug, signedIn);
  const eligibility = eligibilityQuery.data;
  const canReview = signedIn && eligibility?.eligible === true;

  const [formOpen, setFormOpen] = useState(false);
  const [justSubmitted, setJustSubmitted] = useState(false);

  const data = reviewsQuery.data;
  const fitTotal = data
    ? FIT_BARS.reduce((sum, bar) => sum + (data.fitCounts?.[bar.key] ?? 0), 0)
    : 0;

  return (
    <View accessibilityLabel="Đánh giá sản phẩm" style={styles.card}>
      <Text style={styles.eyebrow}>Customer Reviews</Text>
      <Text style={styles.title}>Đánh giá từ khách hàng</Text>

      {aiSummary ? (
        <View style={styles.aiCard} accessibilityLabel="Tóm tắt đánh giá bằng AI">
          <View style={styles.aiHead}>
            <Sparkles size={14} color={colors.mocha} strokeWidth={1.8} />
            <Text style={styles.aiEyebrow}>
              Tóm tắt AI · {aiSummary.reviewCount} đánh giá
            </Text>
          </View>
          {aiSummary.prosSummary ? (
            <View style={styles.aiRow}>
              <Text style={styles.aiLabel}>Điểm cộng</Text>
              <Text style={styles.aiText}>{aiSummary.prosSummary}</Text>
            </View>
          ) : null}
          {aiSummary.cautionSummary ? (
            <View style={styles.aiRow}>
              <Text style={styles.aiLabel}>Lưu ý</Text>
              <Text style={styles.aiText}>{aiSummary.cautionSummary}</Text>
            </View>
          ) : null}
          {aiSummary.fitVerdict ? (
            <View style={styles.aiRow}>
              <Text style={styles.aiLabel}>Form dáng</Text>
              <Text style={styles.aiText}>{aiSummary.fitVerdict}</Text>
            </View>
          ) : null}
          <Text style={styles.aiFoot}>
            Tổng hợp tự động từ đánh giá đã xác minh · {aiSummary.modelName}
          </Text>
        </View>
      ) : null}

      {reviewsQuery.isLoading ? (
        <View style={styles.stateBox} accessibilityLiveRegion="polite">
          <ActivityIndicator size="small" color={colors.charcoal} />
          <Text style={styles.stateText}>Đang tải đánh giá…</Text>
        </View>
      ) : reviewsQuery.isError ? (
        <View style={styles.errorBox} accessibilityRole="alert">
          <Text style={styles.errorTitle}>Không lấy được đánh giá</Text>
          <Text style={styles.errorText}>
            {isApiError(reviewsQuery.error)
              ? reviewsQuery.error.detail
              : "Vui lòng kiểm tra kết nối mạng và thử lại."}
          </Text>
          <Button
            label="Thử lại"
            variant="secondary"
            onPress={() => void reviewsQuery.refetch()}
            style={{ marginTop: spacing.sm, alignSelf: "flex-start" }}
          />
        </View>
      ) : data ? (
        <>
          {data.totalCount > 0 ? (
            <View style={styles.summary}>
              <View style={styles.summaryHead}>
                <Text style={styles.averageValue}>
                  {Number(data.averageRating ?? 0).toFixed(1)}
                </Text>
                <View style={styles.summaryMeta}>
                  <Stars rating={Math.round(Number(data.averageRating ?? 0))} size={16} />
                  <Text style={styles.reviewCount}>
                    {data.totalCount} đánh giá đã xác minh
                  </Text>
                </View>
              </View>

              {fitTotal > 0 ? (
                <View style={styles.fitBlock}>
                  <Text style={styles.sectionLabel}>Phản hồi form dáng</Text>
                  <View style={styles.fitBar}>
                    {FIT_BARS.map((bar) => {
                      const count = data.fitCounts?.[bar.key] ?? 0;
                      const pct = fitTotal > 0 ? (count / fitTotal) * 100 : 0;
                      if (pct <= 0) return null;
                      return (
                        <View
                          key={bar.key}
                          style={{
                            width: `${pct}%`,
                            height: "100%",
                            backgroundColor: bar.color,
                          }}
                        />
                      );
                    })}
                  </View>
                  <View style={styles.fitLegend}>
                    {FIT_BARS.map((bar) => {
                      const count = data.fitCounts?.[bar.key] ?? 0;
                      const pct = fitTotal > 0 ? Math.round((count / fitTotal) * 100) : 0;
                      return (
                        <View key={bar.key} style={styles.fitLegendItem}>
                          <View style={[styles.fitDot, { backgroundColor: bar.color }]} />
                          <Text style={styles.fitLegendText}>
                            {bar.label} · {count} ({pct}%)
                          </Text>
                        </View>
                      );
                    })}
                  </View>
                </View>
              ) : null}
            </View>
          ) : null}

          {signedIn && canReview ? (
            <View style={styles.formWrap}>
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Viết đánh giá của bạn"
                accessibilityState={{ expanded: formOpen }}
                onPress={() => {
                  setFormOpen((prev) => !prev);
                  setJustSubmitted(false);
                }}
                style={styles.formToggle}
              >
                <Text style={styles.formToggleText}>Viết đánh giá của bạn</Text>
                {formOpen ? (
                  <ChevronUp size={18} color={colors.charcoal} strokeWidth={1.8} />
                ) : (
                  <ChevronDown size={18} color={colors.charcoal} strokeWidth={1.8} />
                )}
              </Pressable>
              {formOpen ? (
                <ReviewForm
                  slug={slug}
                  purchasedSize={eligibility?.purchasedSize ?? null}
                  onSubmitted={() => {
                    setFormOpen(false);
                    setJustSubmitted(true);
                  }}
                />
              ) : null}
            </View>
          ) : null}

          {justSubmitted ? (
            <View accessibilityRole="alert" style={styles.successBox}>
              <Text style={styles.successText}>Cảm ơn bạn đã gửi đánh giá!</Text>
            </View>
          ) : null}

          {signedIn && eligibility && !eligibility.eligible && eligibility.reason ? (
            <Text style={styles.hintText}>{eligibility.reason}</Text>
          ) : null}

          {data.totalCount === 0 ? (
            <Text style={styles.emptyText}>Chưa có đánh giá nào cho thiết kế này.</Text>
          ) : (
            <View style={styles.reviewList}>
              {data.reviews.map((review) => (
                <ReviewCard key={review.id} review={review} />
              ))}
            </View>
          )}
        </>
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
  aiCard: {
    marginTop: spacing.lg,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: colors.cream,
    padding: spacing.md,
    gap: spacing.sm,
  },
  aiHead: {
    flexDirection: "row",
    alignItems: "center",
    gap: 6,
  },
  aiEyebrow: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 10,
    letterSpacing: 1.4,
    textTransform: "uppercase",
  },
  aiRow: {
    gap: 2,
  },
  aiLabel: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansMedium,
    fontSize: 11,
  },
  aiText: {
    color: colors.charcoal,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 13,
    lineHeight: 19,
  },
  aiFoot: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 10,
    lineHeight: 15,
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
  summary: {
    marginTop: spacing.lg,
    gap: spacing.md,
  },
  summaryHead: {
    flexDirection: "row",
    alignItems: "center",
    gap: spacing.md,
  },
  averageValue: {
    color: colors.charcoal,
    fontFamily: fontFamilies.displayBold,
    fontSize: 40,
    lineHeight: 44,
  },
  summaryMeta: {
    gap: 4,
  },
  reviewCount: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 12,
  },
  starsRow: {
    flexDirection: "row",
    alignItems: "center",
    gap: 2,
  },
  starButton: {
    padding: 2,
  },
  fitBlock: {
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: colors.cream,
    padding: spacing.md,
    gap: spacing.sm,
  },
  sectionLabel: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 10,
    letterSpacing: 1.6,
    textTransform: "uppercase",
  },
  fitBar: {
    flexDirection: "row",
    height: 8,
    borderRadius: radii.pill,
    backgroundColor: colors.beige,
    overflow: "hidden",
  },
  fitLegend: {
    flexDirection: "row",
    flexWrap: "wrap",
    gap: spacing.md,
  },
  fitLegendItem: {
    flexDirection: "row",
    alignItems: "center",
    gap: 6,
  },
  fitDot: {
    width: 8,
    height: 8,
    borderRadius: radii.pill,
  },
  fitLegendText: {
    color: colors.charcoal,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 12,
  },
  emptyText: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 13,
    lineHeight: 19,
    marginTop: spacing.lg,
  },
  reviewList: {
    marginTop: spacing.md,
    borderTopWidth: 1,
    borderTopColor: colors.border,
  },
  reviewCard: {
    paddingVertical: spacing.md,
    borderBottomWidth: StyleSheet.hairlineWidth,
    borderBottomColor: colors.border,
    gap: 6,
  },
  reviewHead: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    gap: spacing.sm,
  },
  reviewerName: {
    flex: 1,
    color: colors.charcoal,
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 13,
  },
  tagRow: {
    flexDirection: "row",
    flexWrap: "wrap",
    alignItems: "center",
    gap: 6,
  },
  verifiedPill: {
    borderRadius: radii.pill,
    borderWidth: 1,
    borderColor: colors.success,
    backgroundColor: colors.mint,
    paddingHorizontal: 8,
    paddingVertical: 1,
  },
  verifiedText: {
    color: colors.success,
    fontFamily: fontFamilies.sansMedium,
    fontSize: 10,
  },
  fitPill: {
    borderRadius: radii.pill,
    borderWidth: 1,
    borderColor: colors.border,
    paddingHorizontal: 8,
    paddingVertical: 1,
  },
  fitPillText: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansMedium,
    fontSize: 10,
  },
  sizePill: {
    borderRadius: radii.pill,
    borderWidth: 1,
    borderColor: colors.border,
    paddingHorizontal: 8,
    paddingVertical: 1,
  },
  sizePillText: {
    color: colors.charcoal,
    fontFamily: fontFamilies.sansMedium,
    fontSize: 10,
  },
  bodyMeta: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 11,
  },
  reviewComment: {
    color: colors.charcoal,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 13,
    lineHeight: 19,
  },
  reviewDate: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 11,
  },
  formWrap: {
    marginTop: spacing.lg,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: colors.cream,
    overflow: "hidden",
  },
  formToggle: {
    minHeight: hitTargets.minHeight,
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    paddingHorizontal: spacing.md,
  },
  formToggleText: {
    color: colors.charcoal,
    fontFamily: fontFamilies.sansSemiBold,
    fontSize: 13,
  },
  form: {
    borderTopWidth: 1,
    borderTopColor: colors.border,
    padding: spacing.md,
    gap: spacing.sm,
  },
  fieldLabel: {
    color: colors.charcoal,
    fontFamily: fontFamilies.sansMedium,
    fontSize: 12,
  },
  fitOptionsRow: {
    flexDirection: "row",
    gap: spacing.sm,
  },
  fitOption: {
    flex: 1,
    minHeight: 40,
    borderRadius: radii.pill,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: colors.ivory,
    alignItems: "center",
    justifyContent: "center",
  },
  fitOptionActive: {
    borderColor: colors.charcoal,
    backgroundColor: colors.charcoal,
  },
  fitOptionText: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansMedium,
    fontSize: 12,
  },
  fitOptionTextActive: {
    color: colors.ivory,
  },
  purchasedNote: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 12,
  },
  dimensionsRow: {
    flexDirection: "row",
    gap: spacing.md,
  },
  dimensionField: {
    flex: 1,
    gap: 4,
  },
  input: {
    minHeight: 44,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: "#FFFFFF",
    paddingHorizontal: spacing.sm,
    color: colors.charcoal,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 13,
  },
  commentInput: {
    minHeight: 88,
    paddingVertical: spacing.sm,
    textAlignVertical: "top",
  },
  counter: {
    alignSelf: "flex-end",
    color: colors.mocha,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 10,
  },
  formError: {
    color: colors.error,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 12,
    lineHeight: 18,
  },
  successBox: {
    marginTop: spacing.md,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.success,
    backgroundColor: colors.mint,
    padding: spacing.md,
  },
  successText: {
    color: colors.charcoal,
    fontFamily: fontFamilies.sansMedium,
    fontSize: 13,
  },
  hintText: {
    color: colors.mocha,
    fontFamily: fontFamilies.sansRegular,
    fontSize: 12,
    lineHeight: 18,
    marginTop: spacing.md,
  },
});
