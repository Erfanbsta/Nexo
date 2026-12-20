import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';

import '../theme/ios_tokens.dart';
import '../theme/nexo_design.dart';

class IosSection extends StatelessWidget {
  const IosSection({
    super.key,
    this.header,
    this.footer,
    required this.children,
  });

  final String? header;
  final String? footer;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 24),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (header != null)
            Padding(
              padding: const EdgeInsets.only(left: 18, right: 18, bottom: 9),
              child: Text(
                header!.toUpperCase(),
                style: TextStyle(
                  color: context.iosSecondary,
                  fontSize: 12,
                  fontWeight: FontWeight.w600,
                  letterSpacing: .55,
                ),
              ),
            ),
          ClipRRect(
            borderRadius: BorderRadius.circular(14),
            child: DecoratedBox(
              decoration: BoxDecoration(
                color: context.iosGroup,
                borderRadius: BorderRadius.circular(14),
                border: Border.all(color: context.iosSeparator.withValues(alpha: .72), width: .7),
              ),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  for (var i = 0; i < children.length; i++) ...[
                    if (i > 0)
                      Padding(
                        padding: const EdgeInsets.only(left: 58),
                        child: Divider(height: .5, thickness: .5, color: context.iosSeparator),
                      ),
                    children[i],
                  ],
                ],
              ),
            ),
          ),
          if (footer != null)
            Padding(
              padding: const EdgeInsets.only(left: 18, right: 18, top: 9),
              child: Text(
                footer!,
                style: TextStyle(
                  color: context.iosSecondary,
                  fontSize: 12.5,
                  height: 1.4,
                ),
              ),
            ),
        ],
      ),
    );
  }
}

class IosTile extends StatelessWidget {
  const IosTile({
    super.key,
    this.icon,
    this.iconColor,
    this.leading,
    required this.title,
    this.subtitle,
    this.value,
    this.titleColor,
    this.trailing,
    this.onTap,
    this.showChevron = true,
    this.enabled = true,
    this.minHeight = 56,
  });

  final IconData? icon;
  final Color? iconColor;
  final Widget? leading;
  final String title;
  final String? subtitle;
  final String? value;
  final Color? titleColor;
  final Widget? trailing;
  final VoidCallback? onTap;
  final bool showChevron;
  final bool enabled;
  final double minHeight;

  @override
  Widget build(BuildContext context) {
    final resolvedIconColor = iconColor ?? context.nexoColors.accent;
    final leadingWidget = leading ??
        (icon == null
            ? const SizedBox(width: 30, height: 30)
            : Container(
                width: 32,
                height: 32,
                decoration: BoxDecoration(
                  color: resolvedIconColor.withValues(alpha: .96),
                  borderRadius: BorderRadius.circular(9),
                ),
                child: Icon(icon, color: Colors.white, size: 17),
              ));

    return Material(
      color: Colors.transparent,
      child: InkWell(
        onTap: enabled ? onTap : null,
        overlayColor: WidgetStateProperty.resolveWith((states) =>
            states.contains(WidgetState.pressed)
                ? context.nexoColors.accent.withValues(alpha: .055)
                : null),
        child: ConstrainedBox(
          constraints: BoxConstraints(minHeight: minHeight),
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
            child: Row(
              children: [
                leadingWidget,
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        title,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(
                          color: enabled ? (titleColor ?? context.iosLabel) : context.iosSecondary,
                          fontSize: 16,
                          letterSpacing: -.15,
                          fontWeight: FontWeight.w400,
                        ),
                      ),
                      if (subtitle != null) ...[
                        const SizedBox(height: 3),
                        Text(
                          subtitle!,
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                          style: TextStyle(
                            color: context.iosSecondary,
                            fontSize: 12,
                            height: 1.3,
                          ),
                        ),
                      ],
                    ],
                  ),
                ),
                if (value != null) ...[
                  const SizedBox(width: 8),
                  ConstrainedBox(
                    constraints: const BoxConstraints(maxWidth: 140),
                    child: Text(
                      value!,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      textAlign: TextAlign.end,
                      style: TextStyle(color: context.iosSecondary, fontSize: 14),
                    ),
                  ),
                ],
                if (trailing != null) ...[
                  const SizedBox(width: 8),
                  ConstrainedBox(
                    constraints: const BoxConstraints(maxWidth: 150),
                    child: trailing!,
                  ),
                ],
                if (showChevron && onTap != null) ...[
                  const SizedBox(width: 5),
                  Icon(CupertinoIcons.chevron_right, color: context.iosSecondary, size: 15),
                ],
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class IosSwitchTile extends StatelessWidget {
  const IosSwitchTile({
    super.key,
    this.icon,
    this.iconColor,
    this.leading,
    required this.title,
    this.subtitle,
    required this.value,
    required this.onChanged,
    this.enabled = true,
  });

  final IconData? icon;
  final Color? iconColor;
  final Widget? leading;
  final String title;
  final String? subtitle;
  final bool value;
  final ValueChanged<bool>? onChanged;
  final bool enabled;

  @override
  Widget build(BuildContext context) {
    return IosTile(
      icon: icon,
      iconColor: iconColor,
      leading: leading,
      title: title,
      subtitle: subtitle,
      showChevron: false,
      enabled: enabled,
      trailing: CupertinoSwitch(
        value: value,
        activeTrackColor: context.nexoColors.success,
        onChanged: enabled ? onChanged : null,
      ),
      onTap: enabled && onChanged != null ? () => onChanged!(!value) : null,
    );
  }
}

class IosPage extends StatelessWidget {
  const IosPage({
    super.key,
    required this.title,
    required this.slivers,
    this.actions = const [],
    this.bottomPadding = 116,
    this.leading,
    this.showBackButton = false,
  });

  final String title;
  final List<Widget> slivers;
  final List<Widget> actions;
  final double bottomPadding;
  final Widget? leading;
  final bool showBackButton;

  @override
  Widget build(BuildContext context) {
    final safeBottom = MediaQuery.paddingOf(context).bottom;
    final effectiveLeading = leading ??
        (showBackButton
            ? CupertinoButton(
                padding: EdgeInsets.zero,
                onPressed: () => Navigator.of(context).maybePop(),
                child: Icon(CupertinoIcons.back, color: context.nexoColors.accent, size: 24),
              )
            : null);
    return Scaffold(
      backgroundColor: context.iosBackground,
      body: CustomScrollView(
        physics: const BouncingScrollPhysics(),
        slivers: [
          SliverAppBar.large(
            pinned: true,
            expandedHeight: 116,
            backgroundColor: context.iosBackground,
            surfaceTintColor: Colors.transparent,
            foregroundColor: context.iosLabel,
            leading: effectiveLeading,
            actions: actions,
            title: Text(title),
          ),
          ...slivers,
          SliverToBoxAdapter(child: SizedBox(height: bottomPadding + safeBottom)),
        ],
      ),
    );
  }
}
