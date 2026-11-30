import { useState } from "react";
import {
  Modal,
  View,
  Text,
  ActivityIndicator,
  TouchableOpacity,
  FlatList,
} from "react-native";
import { useQuery } from "@tanstack/react-query";
import { adminApi, type PendingEmployee } from "@/services/api";
import { useLanguage } from "@/contexts/LanguageContext";
import { styles, NEON, WHITE } from "./adminHomeStyles";

type Props = {
  employee: PendingEmployee;
  isPending: boolean;
  onClose: () => void;
  onApprove: (departmentId: string) => void;
};

export function ApprovalDialog({
  employee,
  isPending,
  onClose,
  onApprove,
}: Props) {
  const { t, locale } = useLanguage();
  const [departmentId, setDepartmentId] = useState("");
  const departmentsQuery = useQuery({
    queryKey: ["admin", "approval-departments"],
    queryFn: () => adminApi.listDepartments(),
  });
  const activeDepartments = (departmentsQuery.data?.data ?? []).filter(
    (department) => department.isActive,
  );

  // Wait for a department choice and avoid sending the same approval twice.
  function submitApproval() {
    if (!departmentId || isPending) return;
    onApprove(departmentId);
  }
  return (
    <Modal visible transparent animationType="slide" onRequestClose={onClose}>
      <View style={styles.modalOverlay}>
        <View style={styles.modalCard}>
          <Text style={styles.modalTitle}>{t("confirmApproval")}</Text>
          <Text style={styles.modalSubtitle}>
            {employee.firstNameAr} {employee.lastNameAr}
          </Text>
          <Text style={styles.modalLabel}>
            {locale === "ar"
              ? "اختر القسم قبل الموافقة"
              : "Choose a department before approval"}
          </Text>
          {departmentsQuery.isLoading && <ActivityIndicator color={NEON} />}
          {departmentsQuery.isError && (
            <TouchableOpacity onPress={() => departmentsQuery.refetch()}>
              <Text style={styles.modalCancelText}>{t("retry")}</Text>
            </TouchableOpacity>
          )}
          {!departmentsQuery.isLoading &&
            !departmentsQuery.isError &&
            activeDepartments.length === 0 && (
              <Text style={styles.modalSubtitle}>
                {locale === "ar"
                  ? "لا توجد أقسام نشطة. أضف قسماً أولاً."
                  : "No active departments. Add a department first."}
              </Text>
            )}
          <FlatList
            style={{ maxHeight: 240 }}
            data={activeDepartments}
            keyExtractor={(department) => department.id}
            renderItem={({ item }) => (
              <TouchableOpacity
                accessibilityRole="radio"
                accessibilityState={{ checked: departmentId === item.id }}
                onPress={() => setDepartmentId(item.id)}
                style={[
                  styles.modalInput,
                  departmentId === item.id && { borderColor: NEON },
                ]}
              >
                <Text style={{ color: WHITE }}>
                  {locale === "ar" ? item.nameAr : item.nameEn}
                </Text>
              </TouchableOpacity>
            )}
          />
          <View style={styles.modalActions}>
            <TouchableOpacity style={styles.modalCancelBtn} onPress={onClose}>
              <Text style={styles.modalCancelText}>{t("cancel")}</Text>
            </TouchableOpacity>
            <TouchableOpacity
              style={[
                styles.approveBtn,
                (!departmentId || isPending) && styles.btnDisabled,
              ]}
              disabled={!departmentId || isPending}
              testID="confirm-account-approval"
              onPress={submitApproval}
            >
              <Text style={styles.approveBtnText}>{t("approve")}</Text>
            </TouchableOpacity>
          </View>
        </View>
      </View>
    </Modal>
  );
}
