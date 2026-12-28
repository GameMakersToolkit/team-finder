import React, { useState } from "react";
import { Post } from "../../../common/models/post.ts";
import { useAuth } from "../../../api/AuthContext.tsx";
import { useReportBrokenDMsPostMutation } from "../../../api/post.ts";
import { toast } from "react-hot-toast";
import { safeGetString, safeParseJsonArray, safeSetString } from "../../../common/utils/storageUtils.ts";

export const ReportBrokenDMsButton: React.FC<{ post: Post }> = ({ post }) => {
    const auth = useAuth();
    const reportMutation = useReportBrokenDMsPostMutation();
    const [reported, setReported] = useState<boolean>(() =>
        safeParseJsonArray(safeGetString("reported_dms")).includes(post.id)
    );

    const onClick = (e: { preventDefault(): void }) => {
        e.preventDefault();

        reportMutation.mutate({
            id: post.id,
        }, {
            onSuccess: () => {
                toast("Thanks for letting us know!");
                const existing = safeParseJsonArray(safeGetString("reported_dms"));
                const deduplicated = Array.from(new Set([post.id, ...existing]));
                safeSetString("reported_dms", JSON.stringify(deduplicated));
                setReported(true);
            }
        });
    };

    return (
        <>
            {auth &&
                <div className="">
                    {!reported &&
                        <a className="hover:underline decoration-stone-50" href="#report" onClick={onClick}>Discord button not working?</a>
                    }
                    {reported &&
                        <span>Thanks, we&apos;ll look into this.</span>
                    }
                </div>
            }
        </>
    )
}
