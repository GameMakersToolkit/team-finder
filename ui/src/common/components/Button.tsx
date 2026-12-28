import * as React from "react";

interface Props extends React.ButtonHTMLAttributes<HTMLButtonElement> {
    variant?: "default" | "primary";
}

export const Button: React.FC<Props> = ({
    children,
    className,
    variant = "default",
    ...props
}) => {
    const classes = [
        "py-2 px-8 shadow-md text-lg",
        variant === "default" ? "bg-lightbg-highlight hover:bg-lightbg" : "",
        variant === "primary" ? "bg-primary-highlight hover:bg-primary text-darkbg" : "",
        props.disabled ? "opacity-50" : "",
        className ?? "",
    ]
        .filter(Boolean)
        .join(" ");

    return (
        <button
            className={classes}
            {...props}
        >
            {children}
        </button>
    );
};
