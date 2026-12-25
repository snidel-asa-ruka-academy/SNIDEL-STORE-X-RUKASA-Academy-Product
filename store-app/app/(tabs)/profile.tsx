import React, { useEffect, useState } from "react";
import { Pressable, ScrollView, Text, View } from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";
import { useRouter, type Href } from "expo-router";
import {
  Award,
  Bell,
  BookOpen,
  ChevronRight,
  Coins,
  Heart,
  KeyRound,
  MapPin,
  QrCode,
  Search,
  Shirt,
  Sparkles,
  Wallet,
} from "lucide-react-native";
import { Badge, Button, LabeledInput, StateView, TopBar } from "@/components/ui";
import {
  mapFirebaseAuthError,
  signOutUser,
  syncFirebaseUserWithBackend,
  useAddressesQuery,
  useAuthStore,
  useUpdateProfileMutation,
} from "@/features/auth";
import { useLoyaltyOverviewQuery } from "@/features/loyalty";
import { getFirebaseAuth } from "@/lib/firebase";
import { formatVnd } from "@/lib/format";
import { isApiError } from "@/types/problemDetail";
import { colors, fontFamilies } from "@/theme";

function getInitials(name?: string | null): string {
  if (!name?.trim()) return "SN";
  const parts = name.trim().split(/\s+/);
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return `${parts[0][0] ?? ""}${parts[parts.length - 1][0] ?? ""}`.toUpperCase();
}

function getRoleLabel(role: string): string {
  switch (role) {
    case "ADMIN":
      return "Quản trị viên";
    case "STAFF":
      return "Nhân viên";
    default:
      return "Thành viên";
  }
}

export default function ProfileScreen() {
  const router = useRouter();
  const { profile, firebaseUser, initialized, syncing, lockedMessage } = useAuthStore();
  const addressesQuery = useAddressesQuery(Boolean(profile));
  const loyaltyQuery = useLoyaltyOverviewQuery(Boolean(profile));
  const updateProfileMutation = useUpdateProfileMutation();

  const [editingProfile, setEditingProfile] = useState(false);
  const [fullName, setFullName] = useState("");
  const [phone, setPhone] = useState("");
  const [profileNotice, setProfileNotice] = useState<string | null>(null);
  const [profileError, setProfileError] = useState<string | null>(null);

  useEffect(() => {
    if (profile) {
      setFullName(profile.fullName);
      setPhone(profile.phone ?? "");
    }
  }, [profile]);

  const defaultAddress =
    addressesQuery.data?.find((a) => a.isDefault) ?? addressesQuery.data?.[0];

  const handleSaveProfile = async () => {
    setProfileNotice(null);
    setProfileError(null);
    if (fullName.trim().length < 2) {
      setProfileError("Họ và tên cần tối thiểu 2 ký tự.");
      return;
    }

    try {
      await updateProfileMutation.mutateAsync({
        fullName: fullName.trim(),
        phone: phone.trim() ? phone.trim() : null,
      });
      setEditingProfile(false);
      setProfileNotice("Đã cập nhật thông tin cá nhân.");
    } catch (error) {
      setProfileError(
        isApiError(error) ? error.detail : mapFirebaseAuthError(error),
      );
    }
  };

  const handleRetrySync = async () => {
    const authUser = getFirebaseAuth()?.currentUser;
    if (!authUser) {
      router.push("/auth");
      return;
    }
    try {
      await syncFirebaseUserWithBackend(authUser);
    } catch (error) {
      setProfileError(mapFirebaseAuthError(error));
    }
  };

  const shortcutItems = [
    ...(profile
      ? [
          {
            label: "Thông báo đơn hàng",
            icon: <Bell size={18} color={colors.textPrimary} strokeWidth={1.8} />,
            onPress: () => router.push("/notifications"),
          },
        ]
      : []),
    {
      label: "Quét mã QR sản phẩm / Đơn hàng",
      icon: <QrCode size={18} color={colors.textPrimary} strokeWidth={1.8} />,
      onPress: () => router.push("/qr-scanner"),
    },
    {
      label: "Phòng thử đồ AI (Virtual Try-On)",
      icon: <Sparkles size={18} color={colors.textPrimary} strokeWidth={1.8} />,
      onPress: () => router.push("/ai-tryon"),
    },
    {
      label: "Tủ đồ số (Digital Closet)",
      icon: <Shirt size={18} color={colors.textPrimary} strokeWidth={1.8} />,
      onPress: () => router.push("/closet"),
    },
    {
      label: "Sản phẩm yêu thích",
      icon: <Heart size={18} color={colors.textPrimary} strokeWidth={1.8} />,
      onPress: () => router.push("/wishlist" as Href),
    },
    {
      label: "My Select (Lookbook của tôi)",
      icon: <BookOpen size={18} color={colors.textPrimary} strokeWidth={1.8} />,
      onPress: () => router.push("/my-select" as Href),
    },
    {
      label: "Tra cứu đơn hàng không cần đăng nhập",
      icon: <Search size={18} color={colors.textPrimary} strokeWidth={1.8} />,
      onPress: () => router.push("/guest-lookup"),
    },
    {
      label: "Khôi phục mật khẩu & Xác thực Email",
      icon: <KeyRound size={18} color={colors.textPrimary} strokeWidth={1.8} />,
      onPress: () => router.push("/auth/recovery"),
    },
  ];

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: colors.background }} edges={["top"]}>
      <TopBar title="Hồ sơ" leftMode="none" />

      <ScrollView
        showsVerticalScrollIndicator={false}
        contentContainerStyle={{ paddingHorizontal: 16, paddingBottom: 28, gap: 14 }}
      >
        {lockedMessage ? (
          <View
            style={{
              backgroundColor: "#FDF2F3",
              borderRadius: 20,
              borderWidth: 1,
              borderColor: colors.error,
              padding: 14,
            }}
          >
            <Text className="font-sans text-xs leading-5 text-danger">{lockedMessage}</Text>
          </View>
        ) : null}

        {!initialized || syncing ? (
          <StateView kind="loading" title="Đang đồng bộ thông tin tài khoản..." />
        ) : firebaseUser && !profile ? (
          <StateView
            kind="error"
            title="Chưa đồng bộ được tài khoản với máy chủ"
            message={
              profileError ??
              "Bạn đã đăng nhập Firebase nhưng chưa thể kết nối tới API cửa hàng."
            }
            actionLabel="Thử đồng bộ lại"
            onAction={() => void handleRetrySync()}
          />
        ) : profile ? (
          <>
            <View
              style={{
                backgroundColor: "#FFFFFF",
                borderRadius: 24,
                borderWidth: 1,
                borderColor: colors.border,
                padding: 16,
                gap: 12,
              }}
            >
              <View className="flex-row items-center gap-3">
                <View
                  style={{
                    width: 56,
                    height: 56,
                    borderRadius: 9999,
                    backgroundColor: colors.beige,
                    alignItems: "center",
                    justifyContent: "center",
                  }}
                >
                  <Text className="font-display text-lg text-charcoal">
                    {getInitials(profile.fullName)}
                  </Text>
                </View>
                <View style={{ flex: 1, gap: 2 }}>
                  <Text className="font-display text-lg text-charcoal">
                    {profile.fullName}
                  </Text>
                  <Text className="font-sans text-xs text-mocha" numberOfLines={1}>
                    {profile.email}
                  </Text>
                  {profile.phone ? (
                    <Text className="font-sans text-xs text-mocha">{profile.phone}</Text>
                  ) : null}
                </View>
              </View>

              <View className="flex-row flex-wrap gap-2">
                <Badge label={getRoleLabel(profile.role)} tone="lavender" />
                <Badge
                  label={
                    firebaseUser?.emailVerified
                      ? "Email đã xác thực"
                      : "Email chưa xác thực"
                  }
                  tone={firebaseUser?.emailVerified ? "mint" : "blush"}
                />
              </View>

              {profileNotice ? (
                <Text className="font-sans text-xs text-success">{profileNotice}</Text>
              ) : null}
              {profileError ? (
                <Text className="font-sans text-xs text-danger">{profileError}</Text>
              ) : null}

              {editingProfile ? (
                <View style={{ gap: 10 }}>
                  <LabeledInput
                    label="Họ và tên *"
                    value={fullName}
                    onChangeText={setFullName}
                  />
                  <LabeledInput
                    label="Số điện thoại"
                    value={phone}
                    onChangeText={setPhone}
                    keyboardType="phone-pad"
                    placeholder="0901234567"
                  />
                  <View className="flex-row gap-2">
                    <View style={{ flex: 1 }}>
                      <Button
                        label="Hủy"
                        variant="secondary"
                        fullWidth
                        onPress={() => {
                          setEditingProfile(false);
                          setFullName(profile.fullName);
                          setPhone(profile.phone ?? "");
                          setProfileError(null);
                        }}
                      />
                    </View>
                    <View style={{ flex: 1 }}>
                      <Button
                        label="Lưu thay đổi"
                        fullWidth
                        loading={updateProfileMutation.isPending}
                        onPress={() => void handleSaveProfile()}
                      />
                    </View>
                  </View>
                </View>
              ) : (
                <Button
                  label="Chỉnh sửa hồ sơ"
                  variant="secondary"
                  fullWidth
                  onPress={() => {
                    setProfileNotice(null);
                    setProfileError(null);
                    setEditingProfile(true);
                  }}
                />
              )}
            </View>

            <View
              style={{
                backgroundColor: "#FFFFFF",
                borderRadius: 24,
                borderWidth: 1,
                borderColor: colors.border,
                padding: 16,
                gap: 10,
              }}
            >
              <View className="flex-row items-center justify-between">
                <View className="flex-row items-center gap-2">
                  <Award size={16} color={colors.textPrimary} strokeWidth={1.8} />
                  <Text className="font-display text-base text-charcoal">SNIDEL Club</Text>
                </View>
                {loyaltyQuery.data ? (
                  <Badge label={loyaltyQuery.data.tierDisplayName} tone="lavender" />
                ) : null}
              </View>

              {loyaltyQuery.isLoading ? (
                <Text className="font-sans text-xs text-mocha">
                  Đang tải thông tin SNIDEL Club...
                </Text>
              ) : loyaltyQuery.isError ? (
                <View style={{ gap: 6 }}>
                  <Text className="font-sans text-xs text-danger">
                    Không lấy được thông tin SNIDEL Club. Vui lòng thử lại.
                  </Text>
                  <Pressable
                    accessibilityRole="button"
                    accessibilityLabel="Thử lại thông tin SNIDEL Club"
                    onPress={() => void loyaltyQuery.refetch()}
                    style={{ minHeight: 36, justifyContent: "center", alignSelf: "flex-start" }}
                  >
                    <Text className="font-sans text-xs text-charcoal underline">Thử lại</Text>
                  </Pressable>
                </View>
              ) : loyaltyQuery.data ? (
                <>
                  <View className="flex-row gap-3">
                    <View
                      style={{
                        flex: 1,
                        backgroundColor: colors.cream,
                        borderRadius: 16,
                        padding: 12,
                        gap: 4,
                      }}
                    >
                      <View className="flex-row items-center gap-1.5">
                        <Coins size={13} color={colors.mocha} strokeWidth={1.8} />
                        <Text
                          style={{
                            fontFamily: fontFamilies.sansSemiBold,
                            fontSize: 10,
                            letterSpacing: 1.2,
                            color: colors.mocha,
                          }}
                        >
                          ĐIỂM TÍCH LŨY
                        </Text>
                      </View>
                      <Text className="font-display text-xl text-charcoal">
                        {loyaltyQuery.data.pointsBalance.toLocaleString("vi-VN")}
                      </Text>
                    </View>
                    <View
                      style={{
                        flex: 1,
                        backgroundColor: colors.cream,
                        borderRadius: 16,
                        padding: 12,
                        gap: 4,
                      }}
                    >
                      <View className="flex-row items-center gap-1.5">
                        <Wallet size={13} color={colors.mocha} strokeWidth={1.8} />
                        <Text
                          style={{
                            fontFamily: fontFamilies.sansSemiBold,
                            fontSize: 10,
                            letterSpacing: 1.2,
                            color: colors.mocha,
                          }}
                        >
                          STORE CREDIT
                        </Text>
                      </View>
                      <Text className="font-display text-xl text-charcoal">
                        {formatVnd(loyaltyQuery.data.storeCreditBalance)}
                      </Text>
                    </View>
                  </View>
                  <Text className="font-sans text-xs leading-5 text-mocha">
                    {loyaltyQuery.data.nextTierDisplayName
                      ? `Còn ${formatVnd(loyaltyQuery.data.amountToNextTier)} để nâng hạng ${loyaltyQuery.data.nextTierDisplayName}.`
                      : "Bạn đang ở hạng thành viên cao nhất của SNIDEL Club."}
                  </Text>
                </>
              ) : null}
            </View>

            <View
              style={{
                backgroundColor: "#FFFFFF",
                borderRadius: 24,
                borderWidth: 1,
                borderColor: colors.border,
                padding: 16,
                gap: 10,
              }}
            >
              <View className="flex-row items-center justify-between">
                <View className="flex-row items-center gap-2">
                  <MapPin size={16} color={colors.textPrimary} strokeWidth={1.8} />
                  <Text className="font-display text-base text-charcoal">
                    Sổ địa chỉ giao hàng
                  </Text>
                </View>
                <Pressable
                  accessibilityRole="button"
                  accessibilityLabel="Quản lý sổ địa chỉ"
                  onPress={() => router.push("/addresses")}
                  style={{ minHeight: 36, justifyContent: "center" }}
                >
                  <Text className="font-sans text-xs text-mocha underline">Quản lý</Text>
                </Pressable>
              </View>

              {addressesQuery.isLoading ? (
                <Text className="font-sans text-xs text-mocha">
                  Đang tải địa chỉ giao hàng...
                </Text>
              ) : addressesQuery.isError ? (
                <Text className="font-sans text-xs text-danger">
                  Không lấy được sổ địa chỉ. Vui lòng thử lại sau.
                </Text>
              ) : defaultAddress ? (
                <>
                  <Badge label={defaultAddress.isDefault ? "Mặc định" : "Đã lưu"} tone="mint" />
                  <Text className="font-sans text-sm text-charcoal">
                    {defaultAddress.streetLine}, {defaultAddress.ward}
                    {defaultAddress.district ? `, ${defaultAddress.district}` : ""},{" "}
                    {defaultAddress.province} · {defaultAddress.phone}
                  </Text>
                </>
              ) : (
                <Text className="font-sans text-xs text-mocha">
                  Bạn chưa lưu địa chỉ giao hàng nào. Bấm Quản lý để thêm mới.
                </Text>
              )}
            </View>
          </>
        ) : (
          <View
            style={{
              backgroundColor: "#FFFFFF",
              borderRadius: 24,
              borderWidth: 1,
              borderColor: colors.border,
              padding: 16,
              gap: 12,
            }}
          >
            <View>
              <Text className="font-display text-lg text-charcoal">
                Khách hàng SNIDEL
              </Text>
              <Text className="mt-1 font-sans text-xs leading-5 text-mocha">
                Đăng nhập hoặc đăng ký để lưu sổ địa chỉ, theo dõi đơn hàng và đồng bộ giỏ hàng.
              </Text>
            </View>
            <Button
              label="Đăng nhập / Đăng ký"
              fullWidth
              onPress={() => router.push("/auth")}
            />
          </View>
        )}

        <View
          style={{
            backgroundColor: "#FFFFFF",
            borderRadius: 24,
            borderWidth: 1,
            borderColor: colors.border,
            overflow: "hidden",
          }}
        >
          {shortcutItems.map((row, idx) => (
            <Pressable
              key={row.label}
              accessibilityRole="button"
              accessibilityLabel={row.label}
              onPress={row.onPress}
              style={{
                minHeight: 52,
                paddingHorizontal: 16,
                flexDirection: "row",
                alignItems: "center",
                justifyContent: "space-between",
                borderTopWidth: idx === 0 ? 0 : 1,
                borderTopColor: colors.border,
              }}
            >
              <View className="flex-row items-center gap-3">
                {row.icon}
                <Text className="font-sans text-sm text-charcoal">{row.label}</Text>
              </View>
              <ChevronRight size={18} color={colors.mocha} strokeWidth={1.8} />
            </Pressable>
          ))}
        </View>

        {profile ? (
          <Button
            label="Đăng xuất"
            variant="secondary"
            fullWidth
            onPress={() => void signOutUser()}
          />
        ) : null}
      </ScrollView>
    </SafeAreaView>
  );
}
