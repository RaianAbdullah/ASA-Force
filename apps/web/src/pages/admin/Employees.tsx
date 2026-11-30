import { EmployeeNotesDialog } from "./EmployeeNotesDialog";
import { useLanguage } from "@/contexts/LanguageContext";
import React, { useState } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import {
  adminApi,
  departmentApi,
  type EmployeeSummaryDto,
} from "@/services/api";
import { loadSession } from "@/services/auth";
import { queryKeys } from "@/services/queryKeys";
import { useToast } from "@/hooks/use-toast";
import { PageHeader } from "@/components/shared/PageHeader";
import { LoadingSpinner } from "@/components/shared/LoadingSpinner";
import { Card } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Badge } from "@/components/ui/badge";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import {
  Form,
  FormControl,
  FormField,
  FormItem,
  FormLabel,
  FormMessage,
} from "@/components/ui/form";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import * as z from "zod";
import {
  Search,
  Plus,
  UserCog,
  Loader2,
  Copy,
  Check,
  StickyNote,
} from "lucide-react";

const employeeSchema = z.object({
  fullNameEn: z.string().max(300).optional(),
  nationalId: z.string().min(10, "رقم الهوية يجب أن يكون 10 أرقام على الأقل"),
  firstNameAr: z.string().min(2, "الاسم الأول مطلوب"),
  middleNameAr: z.string().optional(),
  lastNameAr: z.string().min(2, "الاسم الأخير مطلوب"),
  phoneNumber: z.string().min(9, "رقم الجوال غير صحيح"),
  departmentId: z.string().optional(),
  role: z.enum([
    "SYSTEM_ADMIN",
    "MAIN_MANAGER",
    "DEPARTMENT_MANAGER",
    "WEEKEND_MANAGER",
    "RESPONSIBLE_OFFICER",
    "EMPLOYEE",
  ]),
});

export const Employees: React.FC = () => {
  const { locale } = useLanguage();
  // Keep the values this screen needs to remember, such as form input.
  const [editingEmployee, setEditingEmployee] =
    useState<EmployeeSummaryDto | null>(null);
  const [englishName, setEnglishName] = useState("");
  // Show the English name when it exists; otherwise show the Arabic name.
  function employeeName(employee: EmployeeSummaryDto): string {
    if (locale === "en" && employee.fullNameEn?.trim()) {
      return employee.fullNameEn;
    }

    const nameParts: string[] = [];
    if (employee.firstNameAr) nameParts.push(employee.firstNameAr);
    if (employee.middleNameAr) nameParts.push(employee.middleNameAr);
    if (employee.lastNameAr) nameParts.push(employee.lastNameAr);
    return nameParts.join(" ");
  }

  function departmentName(employee: EmployeeSummaryDto): string {
    if (locale === "en") {
      return employee.departmentNameEn || employee.departmentNameAr || "—";
    }
    return employee.departmentNameAr || employee.departmentNameEn || "—";
  }
  const [searchTerm, setSearchTerm] = useState("");
  const [departmentFilter, setDepartmentFilter] = useState<string>("all");
  const [isAddOpen, setIsAddOpen] = useState(false);
  const [tempPassword, setTempPassword] = useState<string | null>(null);
  const [noteEmployee, setNoteEmployee] = useState<EmployeeSummaryDto | null>(
    null,
  );
  const session = loadSession();
  const canManageNotes = session?.role === "DEPARTMENT_MANAGER";

  const { toast } = useToast();
  const queryClient = useQueryClient();

  // Load saved data. The query also tells the screen when it is loading or has failed.
  const { data: employees, isLoading: isLoadingEmployees } = useQuery({
    queryKey: queryKeys.admin.employeesAll,
    queryFn: adminApi.listAllEmployees,
  });

  const { data: departments } = useQuery({
    queryKey: queryKeys.departments.active,
    queryFn: departmentApi.listActive,
  });

  const form = useForm<z.infer<typeof employeeSchema>>({
    resolver: zodResolver(employeeSchema),
    defaultValues: {
      nationalId: "",
      firstNameAr: "",
      middleNameAr: "",
      lastNameAr: "",
      phoneNumber: "",
      role: "EMPLOYEE",
    },
  });

  // Send a change to the server, then handle success or show an error.
  const createEmployee = useMutation({
    mutationFn: (data: z.infer<typeof employeeSchema>) =>
      adminApi.createEmployee(data),
    onSuccess: (res) => {
      setTempPassword(res.tempPassword);
      toast({ title: "تمت الإضافة", description: "تمت إضافة الموظف بنجاح" });
      queryClient.invalidateQueries({ queryKey: queryKeys.admin.employeesAll });
      queryClient.invalidateQueries({
        queryKey: queryKeys.admin.employeesActive,
      });
    },
    onError: (error: any) => {
      toast({
        title: "خطأ",
        description: error.message || "فشل إضافة الموظف",
        variant: "destructive",
      });
    },
  });

  const saveEnglishName = useMutation({
    mutationFn: () =>
      adminApi.updateEmployee(editingEmployee!.id, {
        fullNameEn: englishName.trim(),
      }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: queryKeys.admin.employeesAll });
      queryClient.invalidateQueries({
        queryKey: queryKeys.admin.employeesActive,
      });
      setEditingEmployee(null);
    },
    onError: (error: Error) =>
      toast({
        title: locale === "en" ? "Could not save" : "تعذر الحفظ",
        description: error.message,
        variant: "destructive",
      }),
  });

  // An employee stays in the list only when both filters match.
  function matchesFilters(employee: EmployeeSummaryDto): boolean {
    const nameParts = [
      employee.firstNameAr,
      employee.middleNameAr,
      employee.lastNameAr,
      employee.fullNameEn,
    ];
    const fullName = nameParts.filter(Boolean).join(" ").toLocaleLowerCase();
    const searchText = searchTerm.toLocaleLowerCase();
    const matchesName = fullName.includes(searchText);
    const matchesId = employee.nationalId.includes(searchTerm);

    if (!matchesName && !matchesId) {
      return false;
    }
    if (
      departmentFilter !== "all" &&
      employee.departmentId !== departmentFilter
    ) {
      return false;
    }
    return true;
  }

  const filteredEmployees = employees?.filter(matchesFilters);

  const roleMap: Record<string, string> = {
    SYSTEM_ADMIN: "مدير نظام",
    MAIN_MANAGER: "مدير عام",
    DEPARTMENT_MANAGER: "مدير قسم",
    WEEKEND_MANAGER: "مدير عطلة",
    RESPONSIBLE_OFFICER: "ضابط مسؤول",
    EMPLOYEE: "موظف",
  };

  return (
    <div className="space-y-6">
      <PageHeader
        title="إدارة الموظفين"
        description="عرض وإدارة بيانات موظفي النظام"
        action={
          <Button
            onClick={() => {
              form.reset();
              setTempPassword(null);
              setIsAddOpen(true);
            }}
            className="gap-2"
          >
            <Plus className="h-4 w-4" /> إضافة موظف
          </Button>
        }
      />

      <Card className="bg-card border-border shadow-sm">
        <div className="p-4 border-b border-border flex flex-col md:flex-row gap-4 items-center justify-between bg-black/10">
          <div className="relative w-full md:w-80">
            <Search className="absolute right-3 top-1/2 -translate-y-1/2 h-4 w-4 text-muted-foreground" />
            <Input
              placeholder="بحث بالاسم أو رقم الهوية..."
              className="pl-4 pr-10 bg-card border-border"
              value={searchTerm}
              onChange={(e) => setSearchTerm(e.target.value)}
            />
          </div>
          <div className="w-full md:w-64">
            <Select
              value={departmentFilter}
              onValueChange={setDepartmentFilter}
            >
              <SelectTrigger dir="rtl" className="bg-card">
                <SelectValue placeholder="تصفية حسب القسم" />
              </SelectTrigger>
              <SelectContent dir="rtl">
                <SelectItem value="all">جميع الأقسام</SelectItem>
                {departments?.map((d) => (
                  <SelectItem key={d.id} value={d.id}>
                    <span translate="no">
                      {locale === "en"
                        ? d.nameEn || d.nameAr
                        : d.nameAr || d.nameEn}
                    </span>
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
        </div>

        {isLoadingEmployees ? (
          <div className="p-8">
            <LoadingSpinner />
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-sm text-right">
              <thead className="text-xs text-muted-foreground bg-black/20 uppercase border-b border-border">
                <tr>
                  <th className="px-6 py-4 font-medium">الاسم</th>
                  <th className="px-6 py-4 font-medium text-center">
                    رقم الهوية
                  </th>
                  <th className="px-6 py-4 font-medium text-center">القسم</th>
                  <th className="px-6 py-4 font-medium text-center">
                    الصلاحية
                  </th>
                  <th className="px-6 py-4 font-medium text-center">الحالة</th>
                  <th className="px-6 py-4 font-medium text-left">إجراءات</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border">
                {filteredEmployees?.map((employee) => (
                  <tr
                    key={employee.id}
                    className="hover:bg-white/5 transition-colors"
                  >
                    <td className="px-6 py-4 font-medium text-foreground">
                      <span translate="no">{employeeName(employee)}</span>
                    </td>
                    <td
                      className="px-6 py-4 text-center font-mono text-muted-foreground"
                      dir="ltr"
                    >
                      {employee.nationalId}
                    </td>
                    <td className="px-6 py-4 text-center">
                      <span translate="no">{departmentName(employee)}</span>
                    </td>
                    <td className="px-6 py-4 text-center">
                      <Badge
                        variant="outline"
                        className="font-normal text-xs bg-black/20"
                      >
                        {roleMap[employee.role] || employee.role}
                      </Badge>
                    </td>
                    <td className="px-6 py-4 text-center">
                      {employee.status === "ACTIVE" ? (
                        <span className="text-[#00E676] text-xs px-2 py-1 bg-[#00E676]/10 rounded-full">
                          نشط
                        </span>
                      ) : (
                        <span className="text-muted-foreground text-xs px-2 py-1 bg-black/20 rounded-full">
                          غير نشط
                        </span>
                      )}
                    </td>
                    <td className="px-6 py-4 text-left">
                      <div className="flex items-center justify-end gap-1">
                        {canManageNotes &&
                          session?.departmentNameAr ===
                            employee.departmentNameAr && (
                            <Button
                              variant="ghost"
                              size="icon"
                              title="ملاحظات الموظف"
                              aria-label="ملاحظات الموظف"
                              className="h-8 w-8 text-muted-foreground hover:text-amber-400"
                              onClick={() => setNoteEmployee(employee)}
                            >
                              <StickyNote className="h-4 w-4" />
                            </Button>
                          )}
                        <Button
                          variant="ghost"
                          size="icon"
                          className="h-8 w-8 text-muted-foreground hover:text-primary"
                          disabled={
                            !session?.roles?.some((role) =>
                              ["SYSTEM_ADMIN", "MAIN_MANAGER"].includes(role),
                            )
                          }
                          aria-label={
                            locale === "en"
                              ? "Edit English name"
                              : "تعديل الاسم بالإنجليزية"
                          }
                          onClick={() => {
                            setEditingEmployee(employee);
                            setEnglishName(employee.fullNameEn || "");
                          }}
                        >
                          <UserCog className="h-4 w-4" />
                        </Button>
                      </div>
                    </td>
                  </tr>
                ))}
                {filteredEmployees?.length === 0 && (
                  <tr>
                    <td
                      colSpan={6}
                      className="px-6 py-8 text-center text-muted-foreground italic"
                    >
                      لا يوجد موظفين يطابقون معايير البحث
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      <Dialog
        open={!!editingEmployee}
        onOpenChange={(open) => {
          if (!open) setEditingEmployee(null);
        }}
      >
        <DialogContent>
          <DialogHeader>
            <DialogTitle>
              {locale === "en"
                ? "English employee name"
                : "اسم الموظف بالإنجليزية"}
            </DialogTitle>
            <DialogDescription translate="no">
              {editingEmployee
                ? [
                    editingEmployee.firstNameAr,
                    editingEmployee.middleNameAr,
                    editingEmployee.lastNameAr,
                  ]
                    .filter(Boolean)
                    .join(" ")
                : ""}
            </DialogDescription>
          </DialogHeader>
          <label htmlFor="english-name">
            {locale === "en"
              ? "Full name in English (optional)"
              : "الاسم الكامل بالإنجليزية (اختياري)"}
          </label>
          <Input
            id="english-name"
            dir="ltr"
            maxLength={300}
            value={englishName}
            onChange={(e) => setEnglishName(e.target.value)}
          />
          <p className="text-sm text-muted-foreground">
            {locale === "en"
              ? "The Arabic name is shown when no English name is saved."
              : "يظهر الاسم العربي إذا لم يُحفظ اسم بالإنجليزية."}
          </p>
          <Button
            disabled={saveEnglishName.isPending}
            onClick={() => saveEnglishName.mutate()}
          >
            {locale === "en" ? "Save" : "حفظ"}
          </Button>
        </DialogContent>
      </Dialog>

      {noteEmployee && (
        <EmployeeNotesDialog
          employeeId={noteEmployee.id}
          employeeLabel={`${employeeName(noteEmployee)} — ${departmentName(noteEmployee)}`}
          onClose={() => setNoteEmployee(null)}
        />
      )}

      <Dialog open={isAddOpen} onOpenChange={setIsAddOpen}>
        <DialogContent className="sm:max-w-[500px] bg-card border-border">
          <DialogHeader>
            <DialogTitle className="text-right">إضافة موظف جديد</DialogTitle>
            <DialogDescription className="text-right">
              إضافة موظف مباشرة إلى النظام دون الحاجة لانتظار طلب تسجيل.
            </DialogDescription>
          </DialogHeader>

          {tempPassword ? (
            <div className="space-y-6 pt-4 text-center">
              <div className="w-16 h-16 bg-primary/10 text-primary rounded-full flex items-center justify-center mx-auto mb-4 border border-primary/20">
                <Check className="h-8 w-8" />
              </div>
              <h3 className="text-xl font-bold">تم الإنشاء بنجاح</h3>
              <p className="text-sm text-muted-foreground">
                يرجى تزويد الموظف برقم الهوية وكلمة المرور المؤقتة أدناه. سيُطلب
                منه تغييرها عند أول تسجيل دخول.
              </p>
              <div className="bg-black/40 border border-border p-4 rounded-xl flex items-center justify-between">
                <span className="font-mono text-2xl tracking-widest text-primary font-bold">
                  {tempPassword}
                </span>
                <Button
                  variant="outline"
                  size="icon"
                  onClick={() => {
                    navigator.clipboard.writeText(tempPassword);
                    toast({ description: "تم نسخ كلمة المرور" });
                  }}
                >
                  <Copy className="h-4 w-4" />
                </Button>
              </div>
              <Button className="w-full" onClick={() => setIsAddOpen(false)}>
                إغلاق
              </Button>
            </div>
          ) : (
            <Form {...form}>
              <form
                onSubmit={form.handleSubmit((d) => {
                  const payload = {
                    ...d,
                    middleNameAr: d.middleNameAr?.trim() || undefined,
                    departmentId:
                      d.departmentId === "none" || !d.departmentId
                        ? undefined
                        : d.departmentId,
                  };
                  createEmployee.mutate(payload);
                })}
                className="space-y-4 pt-4"
              >
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <FormField
                    control={form.control}
                    name="firstNameAr"
                    render={({ field }) => (
                      <FormItem>
                        <FormLabel>الاسم الأول</FormLabel>
                        <FormControl>
                          <Input className="bg-black/20" {...field} />
                        </FormControl>
                        <FormMessage />
                      </FormItem>
                    )}
                  />
                  <FormField
                    control={form.control}
                    name="lastNameAr"
                    render={({ field }) => (
                      <FormItem>
                        <FormLabel>الاسم الأخير</FormLabel>
                        <FormControl>
                          <Input className="bg-black/20" {...field} />
                        </FormControl>
                        <FormMessage />
                      </FormItem>
                    )}
                  />
                </div>
                <FormField
                  control={form.control}
                  name="middleNameAr"
                  render={({ field }) => (
                    <FormItem>
                      <FormLabel>
                        الاسم الأوسط{" "}
                        <span className="text-muted-foreground text-xs">
                          (اختياري)
                        </span>
                      </FormLabel>
                      <FormControl>
                        <Input className="bg-black/20" {...field} />
                      </FormControl>
                      <FormMessage />
                    </FormItem>
                  )}
                />
                <FormField
                  control={form.control}
                  name="fullNameEn"
                  render={({ field }) => (
                    <FormItem>
                      <FormLabel>
                        {locale === "en"
                          ? "Full name in English (optional)"
                          : "الاسم الكامل بالإنجليزية (اختياري)"}
                      </FormLabel>
                      <FormControl>
                        <Input
                          dir="ltr"
                          maxLength={300}
                          {...field}
                          value={field.value || ""}
                        />
                      </FormControl>
                      <FormMessage />
                    </FormItem>
                  )}
                />
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <FormField
                    control={form.control}
                    name="nationalId"
                    render={({ field }) => (
                      <FormItem>
                        <FormLabel>رقم الهوية</FormLabel>
                        <FormControl>
                          <Input
                            className="bg-black/20 text-left"
                            dir="ltr"
                            placeholder="1234567890"
                            {...field}
                          />
                        </FormControl>
                        <FormMessage />
                      </FormItem>
                    )}
                  />
                  <FormField
                    control={form.control}
                    name="phoneNumber"
                    render={({ field }) => (
                      <FormItem>
                        <FormLabel>رقم الجوال</FormLabel>
                        <FormControl>
                          <Input
                            className="bg-black/20 text-left"
                            dir="ltr"
                            placeholder="05XXXXXXXX"
                            {...field}
                          />
                        </FormControl>
                        <FormMessage />
                      </FormItem>
                    )}
                  />
                </div>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <FormField
                    control={form.control}
                    name="role"
                    render={({ field }) => (
                      <FormItem>
                        <FormLabel>الصلاحية</FormLabel>
                        <Select
                          onValueChange={field.onChange}
                          defaultValue={field.value}
                        >
                          <FormControl>
                            <SelectTrigger dir="rtl" className="bg-black/20">
                              <SelectValue />
                            </SelectTrigger>
                          </FormControl>
                          <SelectContent dir="rtl">
                            {Object.entries(roleMap).map(([val, label]) => (
                              <SelectItem key={val} value={val}>
                                {label}
                              </SelectItem>
                            ))}
                          </SelectContent>
                        </Select>
                      </FormItem>
                    )}
                  />
                  <FormField
                    control={form.control}
                    name="departmentId"
                    render={({ field }) => (
                      <FormItem>
                        <FormLabel>القسم (اختياري)</FormLabel>
                        <Select
                          onValueChange={field.onChange}
                          defaultValue={field.value || "none"}
                        >
                          <FormControl>
                            <SelectTrigger dir="rtl" className="bg-black/20">
                              <SelectValue placeholder="بدون قسم" />
                            </SelectTrigger>
                          </FormControl>
                          <SelectContent dir="rtl">
                            <SelectItem value="none">بدون قسم</SelectItem>
                            {departments?.map((d) => (
                              <SelectItem key={d.id} value={d.id}>
                                <span translate="no">
                                  {locale === "en"
                                    ? d.nameEn || d.nameAr
                                    : d.nameAr || d.nameEn}
                                </span>
                              </SelectItem>
                            ))}
                          </SelectContent>
                        </Select>
                      </FormItem>
                    )}
                  />
                </div>
                <div className="flex justify-end gap-2 pt-4 border-t border-border">
                  <Button
                    type="button"
                    variant="outline"
                    onClick={() => setIsAddOpen(false)}
                  >
                    إلغاء
                  </Button>
                  <Button type="submit" disabled={createEmployee.isPending}>
                    {createEmployee.isPending ? (
                      <Loader2 className="h-4 w-4 animate-spin ml-2" />
                    ) : null}{" "}
                    إضافة
                  </Button>
                </div>
              </form>
            </Form>
          )}
        </DialogContent>
      </Dialog>
    </div>
  );
};
