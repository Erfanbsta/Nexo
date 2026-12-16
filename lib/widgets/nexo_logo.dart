
import 'package:flutter/material.dart';

class NexoLogo extends StatelessWidget {
  final double size;

  const NexoLogo({
    super.key,
    this.size = 54,
  });

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      width: size,
      height: size,
      child: CustomPaint(
        painter: _NexoLogoPainter(),
      ),
    );
  }
}

class _NexoLogoPainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    canvas.save();
    canvas.scale(size.width / 64, size.height / 64);

    final outlinePaint = Paint()
      ..color = const Color(0xFF477CE8)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 2.8
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round;

    final innerPaint = Paint()
      ..color = const Color(0xFF70A0F5)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 3.2
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round;

    final shield = Path()
      ..moveTo(32, 5)
      ..lineTo(53, 14)
      ..lineTo(51, 37)
      ..quadraticBezierTo(48, 50, 32, 59)
      ..quadraticBezierTo(16, 50, 13, 37)
      ..lineTo(11, 14)
      ..close();

    canvas.drawPath(shield, outlinePaint);

    final letterN = Path()
      ..moveTo(22, 42)
      ..lineTo(22, 22)
      ..lineTo(42, 42)
      ..lineTo(42, 22);

    canvas.drawPath(letterN, innerPaint);

    canvas.restore();
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
}
