import "../global.css";
import React, { useEffect } from "react";
import { SplashScreen, Stack } from "expo-router";
import { StatusBar } from "expo-status-bar";
import { useFonts } from "expo-font";
import { SafeAreaProvider } from "react-native-safe-area-context";
import { QueryClientProvider } from "@tanstack/react-query";
import { AuthProvider } from "@/features/auth";
import { queryClient } from "@/lib/queryClient";
import { colors } from "@/theme";

void SplashScreen.preventAutoHideAsync().catch(() => {
  // Ignore if splash screen is already hidden (e.g. on web).
});

export default function RootLayout() {
  const [fontsLoaded, fontError] = useFonts({
    NotoSerif_400Regular: require("../assets/fonts/NotoSerif_400Regular.ttf"),
    NotoSerif_500Medium: require("../assets/fonts/NotoSerif_500Medium.ttf"),
    NotoSerif_600SemiBold: require("../assets/fonts/NotoSerif_600SemiBold.ttf"),
    NotoSerif_700Bold: require("../assets/fonts/NotoSerif_700Bold.ttf"),
  });

  useEffect(() => {
    if (fontsLoaded || fontError) {
      void SplashScreen.hideAsync().catch(() => {
        // Ignore on platforms where splash auto-hides.
      });
    }
  }, [fontsLoaded, fontError]);

  if (!fontsLoaded && !fontError) {
    return null;
  }

  return (
    <SafeAreaProvider>
      <QueryClientProvider client={queryClient}>
        <AuthProvider>
          <StatusBar style="dark" />
          <Stack
            screenOptions={{
              headerShown: false,
              contentStyle: { backgroundColor: colors.background },
            }}
          >
            <Stack.Screen name="(tabs)" />
            <Stack.Screen name="onboarding" />
            <Stack.Screen name="search" />
            <Stack.Screen name="filter" options={{ presentation: "modal" }} />
            <Stack.Screen name="product/[slug]" />
            <Stack.Screen name="checkout" />
            <Stack.Screen name="guest-checkout" />
            <Stack.Screen name="sepay-payment" />
            <Stack.Screen name="order-success" />
            <Stack.Screen name="order/[code]" />
            <Stack.Screen name="guest-lookup" />
            <Stack.Screen name="auth/index" />
            <Stack.Screen name="auth/recovery" />
            <Stack.Screen name="addresses" />
            <Stack.Screen name="notifications" />
            <Stack.Screen name="ai-tryon" />
            <Stack.Screen name="voice-stylist" />
            <Stack.Screen name="qr-scanner" options={{ presentation: "modal" }} />
            <Stack.Screen name="my-select" />
            <Stack.Screen name="wishlist" />
            <Stack.Screen
              name="+not-found"
              options={{ headerShown: true, title: "Không tìm thấy trang" }}
            />
          </Stack>
        </AuthProvider>
      </QueryClientProvider>
    </SafeAreaProvider>
  );
}
