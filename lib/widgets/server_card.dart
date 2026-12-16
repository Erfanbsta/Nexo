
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
    const blue = Color(0xFF278DFF);

    return InkWell(
      onTap: onTap,
      borderRadius: BorderRadius.circular(18),
      child: Container(
        margin: const EdgeInsets.only(bottom: 12),
        padding: const EdgeInsets.all(16),
        decoration: BoxDecoration(
          color: const Color(0xFF151F31),
          borderRadius: BorderRadius.circular(18),
          border: Border.all(
            color: selected
                ? blue
                : const Color(0xFF26354C),
            width: selected ? 1.4 : 1,
          ),
        ),
        child: Row(
          children: [
            Icon(
              Icons.dns_rounded,
              color: selected ? blue : Colors.white54,
              size: 28,
            ),
            const SizedBox(width: 13),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    server.name,
                    style: const TextStyle(
                      color: Colors.white,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                  const SizedBox(height: 5),
                  Text(
                    server.protocol,
                    style: const TextStyle(
                      color: Colors.white54,
                      fontSize: 12,
                    ),
                  ),
                ],
              ),
            ),
            if (selected)
              const Icon(
                Icons.check_circle,
                color: blue,
              )
            else
              IconButton(
                onPressed: onDelete,
                icon: const Icon(
                  Icons.delete_outline,
                  color: Colors.white54,
                ),
              ),
          ],
        ),
      ),
    );
  }
}
