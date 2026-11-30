import { StyleSheet, Platform } from "react-native";
export const BG = "#0A0F0D";
export const SURFACE = "rgba(255,255,255,0.07)";
export const BORDER = "rgba(255,255,255,0.12)";
export const NEON = "#00E676";
export const NEON2 = "#00BFA5";
export const GOLD = "#C9963F";
export const WHITE = "#FFFFFF";
export const MUTED = "rgba(255,255,255,0.55)";
export const RED = "#EF4444";

export const styles = StyleSheet.create({
  container: { flex: 1, backgroundColor: BG },

  // Header
  header: {
    flexDirection: "row",
    justifyContent: "space-between",
    alignItems: "center",
    paddingHorizontal: 20,
    paddingBottom: 20,
    backgroundColor: BG,
    overflow: "hidden",
    position: "relative",
  },
  headerGlow: {
    position: "absolute",
    top: -40,
    right: -20,
    width: 180,
    height: 180,
    borderRadius: 90,
    backgroundColor: "rgba(0,230,118,0.05)",
  },
  headerLeft: { flexDirection: "row", alignItems: "center", gap: 12 },
  avatarRing: {
    borderWidth: 1.5,
    borderColor: "rgba(201,150,63,0.5)",
    borderRadius: 28,
    padding: 2,
  },
  avatar: {
    width: 48,
    height: 48,
    borderRadius: 24,
    alignItems: "center",
    justifyContent: "center",
  },
  avatarText: { fontSize: 18, fontFamily: "Inter_700Bold", color: "#0A0F0D" },
  headerRole: { fontSize: 11, color: MUTED, textAlign: "right" },
  headerName: {
    fontSize: 16,
    fontFamily: "Inter_700Bold",
    color: WHITE,
    textAlign: "right",
  },
  headerRight: { flexDirection: "row", alignItems: "center", gap: 4 },
  iconBtn: { padding: 8, borderRadius: 20, backgroundColor: SURFACE },
  badge: {
    backgroundColor: RED,
    borderRadius: 12,
    minWidth: 22,
    height: 22,
    alignItems: "center",
    justifyContent: "center",
    paddingHorizontal: 5,
  },
  badgeText: { fontSize: 11, fontFamily: "Inter_700Bold", color: "#fff" },

  // Icon grid
  grid: {
    flexDirection: "row",
    flexWrap: "wrap",
    padding: 12,
    gap: 10,
    backgroundColor: BG,
  },
  tile: {
    width: "30.5%",
    alignItems: "center",
    paddingVertical: 14,
    backgroundColor: SURFACE,
    borderRadius: 18,
    borderWidth: 1,
    borderColor: BORDER,
    gap: 8,
  },
  tileIcon: {
    width: 52,
    height: 52,
    borderRadius: 16,
    alignItems: "center",
    justifyContent: "center",
  },
  tileLabel: {
    fontSize: 11,
    fontFamily: "Inter_600SemiBold",
    color: WHITE,
    textAlign: "center",
  },

  // Section header
  sectionHeader: {
    flexDirection: "row-reverse",
    alignItems: "center",
    gap: 8,
    paddingHorizontal: 20,
    paddingTop: 18,
    paddingBottom: 10,
  },
  sectionTitle: {
    fontSize: 14,
    fontFamily: "Inter_700Bold",
    color: MUTED,
    textTransform: "uppercase",
    letterSpacing: 0.5,
    textAlign: "right",
  },
  sectionBadge: {
    backgroundColor: "rgba(201,150,63,0.2)",
    borderRadius: 10,
    paddingHorizontal: 8,
    paddingVertical: 2,
  },
  sectionBadgeText: { fontSize: 12, fontFamily: "Inter_700Bold", color: GOLD },

  // Pending list
  list: { paddingHorizontal: 16, gap: 12 },
  emptyList: { flex: 1 },

  // Card with neon right accent
  card: {
    flexDirection: "row-reverse",
    backgroundColor: SURFACE,
    borderRadius: 18,
    borderWidth: 1,
    borderColor: BORDER,
    overflow: "hidden",
  },
  cardAccent: { width: 4, backgroundColor: NEON },
  cardInner: { flex: 1, padding: 16 },

  cardHeader: {
    flexDirection: "row-reverse",
    alignItems: "flex-start",
    gap: 12,
    marginBottom: 14,
  },
  cardInfo: { flex: 1 },
  cardName: {
    fontSize: 15,
    fontFamily: "Inter_600SemiBold",
    color: WHITE,
    textAlign: "right",
  },
  cardId: { fontSize: 13, color: MUTED, marginTop: 2, textAlign: "right" },
  cardMeta: { fontSize: 12, color: MUTED, marginTop: 2, textAlign: "right" },
  statusBadge: {
    backgroundColor: "rgba(245,158,11,0.15)",
    borderRadius: 8,
    paddingHorizontal: 8,
    paddingVertical: 4,
    borderWidth: 1,
    borderColor: "rgba(245,158,11,0.3)",
  },
  statusText: {
    fontSize: 11,
    fontFamily: "Inter_600SemiBold",
    color: "#F59E0B",
  },
  cardActions: { flexDirection: "row", gap: 10 },

  rejectBtn: {
    flex: 1,
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "center",
    gap: 6,
    borderWidth: 1.5,
    borderColor: "rgba(239,68,68,0.5)",
    borderRadius: 14,
    paddingVertical: 11,
    backgroundColor: "rgba(239,68,68,0.08)",
  },
  rejectBtnText: { fontSize: 14, fontFamily: "Inter_600SemiBold", color: RED },

  approveBtn: {
    flex: 1,
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "center",
    gap: 6,
    backgroundColor: NEON,
    borderRadius: 14,
    paddingVertical: 11,
  },
  approveBtnText: {
    fontSize: 14,
    fontFamily: "Inter_600SemiBold",
    color: "#0A0F0D",
  },
  btnDisabled: { opacity: 0.5 },

  centered: {
    flex: 1,
    alignItems: "center",
    justifyContent: "center",
    gap: 12,
    paddingTop: 40,
  },
  retryBtn: {
    backgroundColor: NEON,
    borderRadius: 14,
    paddingHorizontal: 24,
    paddingVertical: 12,
  },
  retryBtnText: {
    fontSize: 14,
    fontFamily: "Inter_600SemiBold",
    color: "#0A0F0D",
  },
  emptyState: {
    flex: 1,
    alignItems: "center",
    justifyContent: "center",
    gap: 8,
    paddingHorizontal: 40,
    paddingTop: 40,
  },
  emptyTitle: {
    fontSize: 18,
    fontFamily: "Inter_700Bold",
    color: WHITE,
    marginTop: 12,
  },
  emptySubtitle: { fontSize: 14, color: MUTED, textAlign: "center" },

  // Modal — dark glass
  modalOverlay: {
    flex: 1,
    backgroundColor: "rgba(0,0,0,0.75)",
    justifyContent: "flex-end",
  },
  modalCard: {
    backgroundColor: "#0D1510",
    borderTopLeftRadius: 28,
    borderTopRightRadius: 28,
    padding: 24,
    gap: 14,
    borderTopWidth: 1,
    borderColor: BORDER,
  },
  modalTitle: {
    fontSize: 18,
    fontFamily: "Inter_700Bold",
    color: WHITE,
    textAlign: "right",
  },
  modalSubtitle: {
    fontSize: 14,
    color: MUTED,
    marginTop: -8,
    textAlign: "right",
  },
  modalLabel: {
    fontSize: 13,
    fontFamily: "Inter_600SemiBold",
    color: "rgba(255,255,255,0.75)",
    textAlign: "right",
  },
  modalInput: {
    borderWidth: 1.5,
    borderColor: BORDER,
    borderRadius: 14,
    paddingHorizontal: 14,
    paddingVertical: 12,
    fontSize: 14,
    color: WHITE,
    minHeight: 80,
    backgroundColor: SURFACE,
    textAlignVertical: "top",
    textAlign: "right",
    ...Platform.select({ web: { outlineWidth: 0 } as any }),
  },
  modalActions: { flexDirection: "row-reverse", gap: 12, marginTop: 4 },
  modalCancelBtn: {
    flex: 1,
    borderWidth: 1.5,
    borderColor: BORDER,
    borderRadius: 14,
    paddingVertical: 14,
    alignItems: "center",
    backgroundColor: SURFACE,
  },
  modalCancelText: {
    fontSize: 14,
    fontFamily: "Inter_600SemiBold",
    color: WHITE,
  },
  modalRejectBtn: {
    flex: 1,
    backgroundColor: RED,
    borderRadius: 14,
    paddingVertical: 14,
    alignItems: "center",
  },
  modalRejectText: {
    fontSize: 14,
    fontFamily: "Inter_600SemiBold",
    color: "#fff",
  },
});
