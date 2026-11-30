import { useState } from "react";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { adminApi, type EmployeeNoteDto } from "@/services/api";
import { queryKeys } from "@/services/queryKeys";
import { useToast } from "@/hooks/use-toast";
import { LoadingSpinner } from "@/components/shared/LoadingSpinner";
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import { Badge } from "@/components/ui/badge";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { Loader2, MessageSquarePlus } from "lucide-react";

type Props = { employeeId: string; employeeLabel: string; onClose: () => void };

// This dialog owns the notes form and the requests needed to save it.
export function EmployeeNotesDialog({
  employeeId,
  employeeLabel,
  onClose,
}: Props) {
  // Keep the values this screen needs to remember, such as form input.
  const [noteText, setNoteText] = useState("");
  const [noteCategory, setNoteCategory] =
    useState<EmployeeNoteDto["category"]>("GENERAL");
  const queryClient = useQueryClient();
  const { toast } = useToast();
  // Load saved data. The query also tells the screen when it is loading or has failed.
  const { data: employeeNotes, isLoading: notesLoading } = useQuery({
    queryKey: queryKeys.admin.employeeNotes(employeeId),
    queryFn: () => adminApi.listEmployeeNotes(employeeId),
  });

  // Send a change to the server, then handle success or show an error.
  const addNoteMutation = useMutation({
    mutationFn: () =>
      adminApi.addEmployeeNote(employeeId, {
        note: noteText.trim(),
        category: noteCategory,
      }),
    onSuccess: () => {
      setNoteText("");
      setNoteCategory("GENERAL");
      queryClient.invalidateQueries({
        queryKey: queryKeys.admin.employeeNotes(employeeId),
      });
      queryClient.invalidateQueries({ queryKey: queryKeys.admin.employeesAll });
      toast({
        title: "تمت إضافة الملاحظة",
        description: "حُفظت الملاحظة في سجل الموظف",
      });
    },
    onError: (error: any) => {
      toast({
        title: "خطأ",
        description: error.message || "تعذر إضافة الملاحظة",
        variant: "destructive",
      });
    },
  });

  const noteCategoryMap: Record<EmployeeNoteDto["category"], string> = {
    GENERAL: "ملاحظة عامة",
    PERFORMANCE: "الأداء",
    CONDUCT: "السلوك",
    COMMENDATION: "إشادة",
  };

  return (
    <Dialog
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
    >
      <DialogContent className="sm:max-w-[620px] bg-card border-border max-h-[85vh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle className="text-right">ملاحظات الموظف</DialogTitle>
          <DialogDescription className="text-right">
            {employeeLabel}
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-4">
          <div className="rounded-xl border border-border bg-black/20 p-4 space-y-3">
            <div className="flex items-center gap-2 font-medium">
              <MessageSquarePlus className="h-4 w-4 text-primary" />
              إضافة ملاحظة جديدة
            </div>
            <Select
              value={noteCategory}
              onValueChange={(value) =>
                setNoteCategory(value as EmployeeNoteDto["category"])
              }
            >
              <SelectTrigger className="bg-card">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {Object.entries(noteCategoryMap).map(([value, label]) => (
                  <SelectItem key={value} value={value}>
                    {label}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
            <Textarea
              value={noteText}
              onChange={(event) => setNoteText(event.target.value)}
              placeholder="اكتب الملاحظة بوضوح وموضوعية..."
              maxLength={2000}
              className="min-h-28 bg-card"
            />
            <div className="flex items-center justify-between gap-3">
              <span className="text-xs text-muted-foreground">
                {noteText.length}/2000
              </span>
              <Button
                disabled={!noteText.trim() || addNoteMutation.isPending}
                onClick={() => addNoteMutation.mutate()}
              >
                {addNoteMutation.isPending && (
                  <Loader2 className="h-4 w-4 animate-spin ml-2" />
                )}
                حفظ الملاحظة
              </Button>
            </div>
          </div>

          <div className="space-y-3">
            <h3 className="font-semibold">سجل الملاحظات</h3>
            {notesLoading ? (
              <LoadingSpinner />
            ) : employeeNotes?.length ? (
              employeeNotes.map((note) => (
                <div
                  key={note.id}
                  className="rounded-xl border border-border p-4 bg-black/10 space-y-2"
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <Badge variant="outline">
                      {noteCategoryMap[note.category]}
                    </Badge>
                    <time className="text-xs text-muted-foreground" dir="ltr">
                      {new Date(note.createdAt).toLocaleString("ar-SA")}
                    </time>
                  </div>
                  <p className="whitespace-pre-wrap leading-7">{note.note}</p>
                  <p className="text-xs text-muted-foreground">
                    أضيفت بواسطة: {note.authorNameAr}
                  </p>
                </div>
              ))
            ) : (
              <div className="rounded-xl border border-dashed border-border p-6 text-center text-muted-foreground">
                لا توجد ملاحظات مسجلة لهذا الموظف
              </div>
            )}
          </div>
        </div>
      </DialogContent>
    </Dialog>
  );
}
