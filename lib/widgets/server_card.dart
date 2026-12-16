
import 'package:flutter/material.dart';
import '../models/server_model.dart';

class ServerCard extends StatelessWidget {
  final ServerModel server;
  final bool selected;
  final VoidCallback onTap;
  final VoidCallback onDelete;

  const ServerCard({
    super.key,
    required this.server,
    required this.selected,
    required this.onTap,
    required this.onDelete,
  });

  @override
  Widget build(BuildContext context) {
    const ink = Color(0xFF18263B);
    const muted = Color(0xFF8794A7);
    const blue = Color(0xFF477CE8);
    const line = Color(0xFFE8EDF4);

    return Material(
      color: Colors.transparent,
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(20),
        child: AnimatedContainer(
          duration: const Duration(milliseconds: 200),
          padding: const EdgeInsets.all(16),
          decoration: BoxDecoration(
            color: Colors.white,
            borderRadius: BorderRadius.circular(20),
            border: Border.all(
              color: selected ? blue : line,
              width: selected ? 1.5 : 1,
            ),
            boxShadow: [
              BoxShadow(
                color: const Color(0xFF243B5A).withValues(alpha: 0.04),
                blurRadius: 18,
                offset: const Offset(0, 7),
              ),
            ],
          ),
          child: Row(
            children: [
              Container(
                width: 46,
                height: 46,
                decoration: BoxDecoration(
                  color: const Color(0xFFEDF3FF),
                  borderRadius: BorderRadius.circular(15),
                ),
                child: const Icon(
                  Icons.public_rounded,
                  color: blue,
                  size: 25,
                ),
              ),
              const SizedBox(width: 14),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      server.name,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                        color: ink,
                        fontSize: 14,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                    const SizedBox(height: 6),
                    Text(
                      server.protocol,
                      style: const TextStyle(
                        color: muted,
                        fontSize: 11,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ],
                ),
              ),
              if (selected)
                const Icon(
                  Icons.check_circle_rounded,
                  color: blue,
                  size: 23,
                )
              else
                IconButton(
                  onPressed: onDelete,
                  tooltip: 'Delete configuration',
                  icon: const Icon(
                    Icons.delete_outline_rounded,
                    color: muted,
                    size: 21,
                  ),
                ),
            ],
          ),
        ),
      ),
    );
  }
}
