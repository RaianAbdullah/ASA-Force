import { ApprovalDialog } from "@/components/admin/ApprovalDialog";
import {
  styles,
  BG,
  NEON,
  NEON2,
  GOLD,
  MUTED,
  RED,
} from "@/components/admin/adminHomeStyles";
import React, { useState, useCallback, useEffect } from "react";
import {
  View,
  Text,
  FlatList,
  TouchableOpacity,
  Alert,
  ActivityIndicator,
  RefreshControl,
  TextInput,
  Modal,
  StatusBar,
} from "react-native";
import { LinearGradient } from "expo-linear-gradient";
import { router } from "expo-router";
import { useSafeAreaInsets } from "react-native-safe-area-context";
import { Ionicons } from "@expo/vector-icons";
import * as Haptics from "expo-haptics";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { adminApi, authApi, PendingEmployee, ApiError } from "@/services/api";
import { loadSession, clearSession } from "@/services/auth";
import { useLanguage } from "@/contexts/LanguageContext";

// ── Midnight Glass palette ────────────────────────────────────────────────────
// ── Nav tile definitions ──────────────────────────────────────────────────────

type NavTile = {
  icon: keyof typeof Ionicons.glyphMap;
  labelKey:
    | "employees"
    | "departments"
    | "schedules"
    | "onDuty"
    | "attendance"
    | "vacations"
    | "notifications"
    | "announcementsTitle";
  route: string;
  color: string;
};

const NAV_TILES: NavTile[] = [
  {
    icon: "people",
    labelKey: "employees",
    route: "/(admin)/employees",
    color: "#60A5FA",
  },
  {
    icon: "business",
    labelKey: "departments",
    route: "/(admin)/departments",
    color: "#A78BFA",
  },
  {
    icon: "calendar",
    labelKey: "schedules",
    route: "/(admin)/schedules",
    color: NEON,
  },
  {
    icon: "radio",
    labelKey: "onDuty",
    route: "/(admin)/on-duty",
    color: NEON2,
  },
  {
    icon: "bar-chart",
    labelKey: "attendance",
    route: "/(admin)/attendance-history",
    color: GOLD,
  },
  {
    icon: "sunny",
    labelKey: "vacations",
    route: "/(admin)/vacations",
    color: "#FB923C",
  },
  {
    icon: "notifications",
    labelKey: "notifications",
    route: "/(admin)/notifications",
    color: RED,
  },
  {
    icon: "megaphone",
    labelKey: "announcementsTitle",
    route: "/(tabs)/announcements",
    color: "#C084FC",
  },
];

function NavTileBtn({ tile, label }: { tile: NavTile; label: string }) {
  return (
    <TouchableOpacity
      style={styles.tile}
      onPress={() => {
        Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Light);
        router.push(tile.route as any);
      }}
      activeOpacity={0.75}
    >
      <View style={[styles.tileIcon, { backgroundColor: tile.color + "18" }]}>
        <Ionicons name={tile.icon} size={26} color={tile.color} />
      </View>
      <Text style={styles.tileLabel} numberOfLines={1}>
        {label}
      </Text>
    </TouchableOpacity>
  );
}

// ── Main Screen ───────────────────────────────────────────────────────────────

export default function AdminPendingScreen() {
  const insets = useSafeAreaInsets();
  const qc = useQueryClient();
  const { t } = useLanguage();

  // Keep the values this screen needs to remember, such as form input.
  const [session, setSession] =
    useState<Awaited<ReturnType<typeof loadSession>>>(null);
  const [rejectModal, setRejectModal] = useState<{
    visible: boolean;
    employee: PendingEmployee | null;
  }>({
    visible: false,
    employee: null,
  });
  const [rejectReason, setRejectReason] = useState("");
  const [employeeToApprove, setEmployeeToApprove] =
    useState<PendingEmployee | null>(null);

  useEffect(() => {
    loadSession().then((savedSession) => {
      if (!savedSession) {
        router.replace("/");
        return;
      }
      setSession(savedSession);
    });
  }, []);

  // Load saved data. The query also tells the screen when it is loading or has failed.
  const { data, isLoading, isError, refetch, isRefetching } = useQuery({
    queryKey: ["admin", "pending"],
    queryFn: () => adminApi.listPending(0, 50),
    refetchInterval: 30_000,
  });

  const pending: PendingEmployee[] = data?.data?.content ?? [];

  // Send a change to the server, then handle success or show an error.
  const approveMutation = useMutation({
    mutationFn: (approval: { employeeId: string; departmentId: string }) =>
      adminApi.approve(approval.employeeId, approval.departmentId),
    onSuccess: () => {
      Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success);
      setEmployeeToApprove(null);
      qc.invalidateQueries({ queryKey: ["admin", "pending"] });
    },
    onError: (err) => {
      Alert.alert(
        t("error"),
        err instanceof ApiError ? err.message : t("approvalFailed"),
      );
    },
  });

  const rejectMutation = useMutation({
    mutationFn: ({ id, reason }: { id: string; reason: string }) =>
      adminApi.reject(id, reason),
    onSuccess: () => {
      Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success);
      setRejectModal({ visible: false, employee: null });
      setRejectReason("");
      qc.invalidateQueries({ queryKey: ["admin", "pending"] });
    },
    onError: (err) => {
      Alert.alert(
        t("error"),
        err instanceof ApiError ? err.message : t("rejectionFailed"),
      );
    },
  });

  function handleApprove(employee: PendingEmployee) {
    // Choose the department before sending the approval to the server.
    setEmployeeToApprove(employee);
  }

  const handleSignOut = useCallback(async () => {
    const current = await loadSession();
    try {
      await authApi.logout(current?.refreshToken);
    } catch {
      /* ignore */
    }
    await clearSession();
    router.replace("/");
  }, []);

  const renderItem = ({ item }: { item: PendingEmployee }) => {
    const isBusy =
      approveMutation.isPending &&
      approveMutation.variables?.employeeId === item.id;
    const regDate = item.registeredAt
      ? new Date(item.registeredAt).toLocaleDateString("ar-SA")
      : "—";

    return (
      <View style={styles.card}>
        {/* Neon right accent stripe */}
        <View style={styles.cardAccent} />
        <View style={styles.cardInner}>
          <View style={styles.cardHeader}>
            <View style={styles.avatar}>
              <Text style={styles.avatarText}>
                {item.firstNameAr?.[0] ?? "?"}
              </Text>
            </View>
            <View style={styles.cardInfo}>
              <Text style={styles.cardName}>
                {item.firstNameAr} {item.lastNameAr}
              </Text>
              <Text style={styles.cardId}>{item.nationalId}</Text>
              <Text style={styles.cardMeta}>
                {item.maskedPhone} · {regDate}
              </Text>
            </View>
            <View style={styles.statusBadge}>
              <Text style={styles.statusText}>{t("pendingBadge")}</Text>
            </View>
          </View>

          <View style={styles.cardActions}>
            <TouchableOpacity
              style={[styles.rejectBtn, isBusy && styles.btnDisabled]}
              onPress={() => {
                setRejectReason("");
                setRejectModal({ visible: true, employee: item });
              }}
              disabled={isBusy}
              activeOpacity={0.8}
            >
              <Ionicons name="close-circle-outline" size={16} color={RED} />
              <Text style={styles.rejectBtnText}>{t("reject")}</Text>
            </TouchableOpacity>

            <TouchableOpacity
              style={[styles.approveBtn, isBusy && styles.btnDisabled]}
              testID={`approve-${item.id}`}
              onPress={() => handleApprove(item)}
              disabled={isBusy}
              activeOpacity={0.8}
            >
              {isBusy ? (
                <ActivityIndicator size="small" color="#0A0F0D" />
              ) : (
                <>
                  <Ionicons
                    name="checkmark-circle-outline"
                    size={16}
                    color="#0A0F0D"
                  />
                  <Text style={styles.approveBtnText}>{t("approve")}</Text>
                </>
              )}
            </TouchableOpacity>
          </View>
        </View>
      </View>
    );
  };

  return (
    <View style={[styles.container, { paddingTop: insets.top }]}>
      <StatusBar barStyle="light-content" backgroundColor={BG} />

      {/* Header */}
      <View style={[styles.header, { paddingTop: insets.top + 16 }]}>
        <View style={styles.headerGlow} />
        {/* Actions LEFT */}
        <View style={styles.headerRight}>
          <TouchableOpacity
            testID="btn-sign-out"
            onPress={handleSignOut}
            style={styles.iconBtn}
          >
            <Ionicons name="log-out-outline" size={22} color={MUTED} />
          </TouchableOpacity>
          <TouchableOpacity
            onPress={() => router.replace("/(tabs)")}
            style={styles.iconBtn}
          >
            <Ionicons name="person-outline" size={22} color={GOLD} />
          </TouchableOpacity>
          {pending.length > 0 && (
            <View style={styles.badge}>
              <Text style={styles.badgeText}>{pending.length}</Text>
            </View>
          )}
        </View>
        {/* Name + avatar RIGHT */}
        <View style={styles.headerLeft}>
          <View style={{ alignItems: "flex-end" }}>
            <Text style={styles.headerRole}>لوحة الإدارة</Text>
            <Text style={styles.headerName}>{session?.nameAr ?? "..."}</Text>
          </View>
          <View style={styles.avatarRing}>
            <LinearGradient colors={[GOLD, "#E8B86D"]} style={styles.avatar}>
              <Text style={styles.avatarText}>
                {session?.nameAr?.[0] ?? "?"}
              </Text>
            </LinearGradient>
          </View>
        </View>
      </View>

      {/* Icon grid nav */}
      <View style={styles.grid}>
        {NAV_TILES.map((tile) => (
          <NavTileBtn
            key={tile.route}
            tile={tile}
            label={t(tile.labelKey as any)}
          />
        ))}
      </View>

      {/* Pending registrations */}
      <View style={styles.sectionHeader}>
        <Text style={styles.sectionTitle}>{t("pendingRegistrations")}</Text>
        {pending.length > 0 && (
          <View style={styles.sectionBadge}>
            <Text style={styles.sectionBadgeText}>{pending.length}</Text>
          </View>
        )}
      </View>

      {isLoading ? (
        <View style={styles.centered}>
          <ActivityIndicator size="large" color={NEON} />
        </View>
      ) : isError ? (
        <View style={styles.centered}>
          <Ionicons name="warning-outline" size={48} color={RED} />
          <TouchableOpacity style={styles.retryBtn} onPress={() => refetch()}>
            <Text style={styles.retryBtnText}>{t("retry")}</Text>
          </TouchableOpacity>
        </View>
      ) : (
        <FlatList
          data={pending}
          keyExtractor={(item) => item.id}
          renderItem={renderItem}
          contentContainerStyle={[
            styles.list,
            pending.length === 0 && styles.emptyList,
            { paddingBottom: insets.bottom + 24 },
          ]}
          refreshControl={
            <RefreshControl
              refreshing={isRefetching}
              onRefresh={refetch}
              tintColor={NEON}
            />
          }
          ListEmptyComponent={
            <View style={styles.emptyState}>
              <Ionicons
                name="checkmark-done-circle-outline"
                size={56}
                color={NEON}
                style={{ opacity: 0.3 }}
              />
              <Text style={styles.emptyTitle}>{t("allCaughtUp")}</Text>
              <Text style={styles.emptySubtitle}>
                {t("noPendingRegistrations")}
              </Text>
            </View>
          }
        />
      )}

      {/* Approval needs an active department, as required by the backend. */}
      {employeeToApprove && (
        <ApprovalDialog
          employee={employeeToApprove}
          isPending={approveMutation.isPending}
          onClose={() => setEmployeeToApprove(null)}
          onApprove={(departmentId) =>
            approveMutation.mutate({
              employeeId: employeeToApprove.id,
              departmentId,
            })
          }
        />
      )}

      {/* Reject modal */}
      <Modal
        visible={rejectModal.visible}
        transparent
        animationType="slide"
        onRequestClose={() =>
          setRejectModal({ visible: false, employee: null })
        }
      >
        <View style={styles.modalOverlay}>
          <View style={styles.modalCard}>
            <Text style={styles.modalTitle}>{t("rejectRegistration")}</Text>
            <Text style={styles.modalSubtitle}>
              {rejectModal.employee?.firstNameAr}{" "}
              {rejectModal.employee?.lastNameAr}
            </Text>

            <Text style={styles.modalLabel}>{t("rejectionReason")}</Text>
            <TextInput
              style={styles.modalInput}
              placeholder={t("rejectionReasonPlaceholder")}
              placeholderTextColor={MUTED}
              value={rejectReason}
              onChangeText={setRejectReason}
              multiline
              numberOfLines={3}
              maxLength={500}
            />

            <View style={styles.modalActions}>
              <TouchableOpacity
                style={styles.modalCancelBtn}
                onPress={() =>
                  setRejectModal({ visible: false, employee: null })
                }
              >
                <Text style={styles.modalCancelText}>{t("cancel")}</Text>
              </TouchableOpacity>
              <TouchableOpacity
                style={[
                  styles.modalRejectBtn,
                  rejectMutation.isPending && styles.btnDisabled,
                ]}
                onPress={() => {
                  if (!rejectModal.employee) return;
                  rejectMutation.mutate({
                    id: rejectModal.employee.id,
                    reason: rejectReason,
                  });
                }}
                disabled={rejectMutation.isPending}
              >
                {rejectMutation.isPending ? (
                  <ActivityIndicator size="small" color="#fff" />
                ) : (
                  <Text style={styles.modalRejectText}>
                    {t("confirmReject")}
                  </Text>
                )}
              </TouchableOpacity>
            </View>
          </View>
        </View>
      </Modal>
    </View>
  );
}
