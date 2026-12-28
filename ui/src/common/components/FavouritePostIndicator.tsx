import * as React from "react";
import { useEffect, useState } from "react";
import { toast } from "react-hot-toast";
import { Post } from "../models/post.ts";
import { useAuth } from "../../api/AuthContext.tsx";
import { useUserInfo } from "../../api/userInfo.ts";
import { useFavouritePostMutation } from "../../api/post.ts";
import favouriteSelectedIcon from "../../assets/icons/bookmark/selected.svg";
import favouriteNotSelectedIcon from "../../assets/icons/bookmark/unselected.svg";
import { ReactSVG } from "react-svg";

export const FavouritePostIndicator: React.FC<{
    post: Post;
    className: string;
}> = ({ post, className }) => {
    const auth = useAuth();
    const userInfo = useUserInfo();
    const favouritePostMutation = useFavouritePostMutation();
    const [isFavourite, setIsFavourite] = useState(post.isFavourite);

    useEffect(() => {
        setIsFavourite(post.isFavourite);
    }, [post.isFavourite]);

    const onClick = () => {
        if (!auth || userInfo.isLoading) {
            toast("You must be logged in to bookmark a post", {
                icon: "🔒",
                id: "favourite-post-info",
            });
            return;
        }

        const nextFavourite = !isFavourite;
        setIsFavourite(nextFavourite);
        favouritePostMutation.mutate(
            {
                postId: post.id,
                isFavourite: nextFavourite,
            },
            {
                onError: () => {
                    setIsFavourite(!nextFavourite);
                },
            }
        );
    };

    return (
        <span
            data-post-id={post.id}
            className={`${className} cursor-pointer`}
            onClick={onClick}
        >
          <ReactSVG
              src={isFavourite ? favouriteSelectedIcon : favouriteNotSelectedIcon}
              desc={isFavourite ? `Click to remove ${post.author}'s post from your bookmarks` : `Click to add ${post.author}'s post to your bookmarks`}
              className="inline-block fill-[color:var(--theme-text)]"
          />
    </span>
    );
};
